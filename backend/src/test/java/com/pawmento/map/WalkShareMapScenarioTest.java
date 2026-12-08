package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.map.application.port.out.LoadStaticMapPort;
import com.pawmento.map.application.port.out.LoadWalkPointsPort;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.support.LocationConsents;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/map/walk-garden-mode.md의 5절(#979-R5)에 있다. 테스트 서버에는 네이버 키가 없어 외부로 요청하지 않는다.
// 키가 있을 때의 요청 형식은 NaverStaticMapAdapterTest가 가짜 서버로 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class WalkShareMapScenarioTest {

	private static final String PASSWORD = "correct-password";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private PetRegistrationPhotos registrationPhotos;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private LocationConsents locationConsents;

	@Autowired
	private RevokeLocationConsentUseCase revokeLocationConsent;

	@Autowired
	private LoadStaticMapPort staticMap;

	@Autowired
	private LoadWalkPointsPort walkPoints;

	@Autowired
	private GetLocationConsentUseCase getLocationConsent;

	private record Guardian(long id, Cookie cookie) {
	}

	@Test
	@DisplayName("#979-S12 공유 카드 지도는 산책을 만든 회원만 요청할 수 있다. 다른 회원은 403, 없는 산책은 404이고, 지도를 받지 못하면 204다")
	void onlyOwnerGetsShareMap() throws Exception {
		Guardian owner = signUpAndLogin();
		Guardian other = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id());

		shareMap(other, walk).andExpect(status().isForbidden());
		shareMap(owner, Long.MAX_VALUE).andExpect(status().isNotFound());
		shareMap(owner, walk).andExpect(status().isNoContent());
	}

	@Test
	@DisplayName("#1007-S21 크기를 묻지 않는 이전 화면은 이전 칸 크기(424x167@2)를, size=large를 보낸 화면은 큰 칸 크기(424x280@2)를 받는다")
	void shareMapSizeFollowsRequest() throws Exception {
		Guardian owner = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id());
		doReturn(Optional.of(new byte[] {1})).when(staticMap).load(any());
		try {
			locationConsents.agree(owner.id());
			shareMap(owner, walk).andExpect(status().isOk()).andExpect(header().string("X-Map-Size", "424x167@2"));
			mockMvc.perform(get("/api/v1/maps/walks/" + walk + "/share-map").param("size", "large").cookie(owner.cookie()))
				.andExpect(status().isOk())
				.andExpect(header().string("X-Map-Size", "424x280@2"));
		}
		finally {
			reset(staticMap);
		}
	}

	@Test
	@DisplayName("#979-S12 위치 동의를 철회한 회원은 지난 산책을 열어도 공유 지도가 204이고 외부 지도에 위치를 보내지 않는다")
	void revokedConsentSendsNoLocationToStaticMap() throws Exception {
		Guardian owner = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id());
		doReturn(Optional.of(new byte[] {1})).when(staticMap).load(any());
		try {
			locationConsents.agree(owner.id());
			shareMap(owner, walk).andExpect(status().isOk()).andExpect(header().exists("X-Map-Center"));

			revokeLocationConsent.revoke(owner.id());
			clearInvocations(staticMap);
			shareMap(owner, walk).andExpect(status().isNoContent());
			verify(staticMap, never()).load(any());
		}
		finally {
			reset(staticMap);
		}
	}

	@Test
	@DisplayName("#979-S12 [동시성] 공유 지도가 좌표를 읽는 중이면 전체 철회는 회원 위치 게이트에서 기다리고, 외부 지도 전송은 철회 수락 전에 끝난다")
	void revokeAllWaitsForShareMapTransfer() throws Exception {
		Guardian owner = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id());
		locationConsents.agree(owner.id());
		long revision = getLocationConsent.get(new GetLocationConsentQuery(owner.id())).revision();
		CountDownLatch reading = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicBoolean revokedBeforeTransfer = new AtomicBoolean();
		var executor = Executors.newFixedThreadPool(2);
		Future<RevokeAllLocationConsentResult>[] revoking = new Future[1];
		doAnswer(invocation -> {
			reading.countDown();
			assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
			return invocation.callRealMethod();
		}).when(walkPoints).loadByWalkId(anyLong());
		doAnswer(invocation -> {
			revokedBeforeTransfer.set(revoking[0].isDone());
			return Optional.of(new byte[] {1});
		}).when(staticMap).load(any());
		try {
			Future<ResultActions> sharing = executor.submit(() -> shareMap(owner, walk));
			assertThat(reading.await(10, TimeUnit.SECONDS)).as("좌표를 읽기 시작").isTrue();
			revoking[0] = executor.submit(() -> revokeLocationConsent
				.revokeAll(new RevokeAllLocationConsentCommand(owner.id(), UUID.randomUUID(), revision)));
			await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(3)).until(() -> !revoking[0].isDone());

			release.countDown();
			sharing.get(10, TimeUnit.SECONDS).andExpect(status().isOk());
			assertThat(revoking[0].get(10, TimeUnit.SECONDS).outcome())
				.isEqualTo(RevokeAllLocationConsentResult.Outcome.ACCEPTED);
			assertThat(revokedBeforeTransfer).as("외부 전송 때 철회가 이미 수락됨").isFalse();

			clearInvocations(staticMap);
			shareMap(owner, walk).andExpect(status().isNoContent());
			verify(staticMap, never()).load(any());
		}
		finally {
			release.countDown();
			executor.shutdownNow();
			reset(staticMap, walkPoints);
		}
	}

	private ResultActions shareMap(Guardian guardian, long walkId) throws Exception {
		return mockMvc.perform(get("/api/v1/maps/walks/" + walkId + "/share-map").cookie(guardian.cookie()));
	}

	private long walk(long petId, long memberId) {
		long walkId = jdbcTemplate.queryForObject("""
				insert into walks (pet_id, created_by, started_at, ended_at, last_activity_at, created_at, updated_at)
				values (?, ?, now() - interval '1 minute', now(), now(), now(), now()) returning id
				""", Long.class, petId, memberId);
		jdbcTemplate.update("""
				insert into walk_points (walk_id, latitude, longitude, recorded_at)
				values (?, 37.5, 127.0, now() - interval '50 seconds'), (?, 37.5001, 127.0001, now() - interval '40 seconds')
				""", walkId, walkId);
		return walkId;
	}

	private long createPet(Guardian guardian) throws Exception {
		MvcResult created = mockMvc
			.perform(post("/api/v1/pets").cookie(guardian.cookie())
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPhotos.addTo("{\"name\":\"콩이\",\"species\":\"DOG\"}", guardian.id())))
			.andExpect(status().isCreated())
			.andReturn();
		return jsonMapper.readTree(created.getResponse().getContentAsString()).get("petId").asLong();
	}

	private Guardian signUpAndLogin() throws Exception {
		String email = "guardian-" + UUID.randomUUID() + "@example.com";
		String body = "{\"email\":\"%s\",\"password\":\"%s\",\"nickname\":\"보호자\",\"verificationToken\":\"%s\"}"
			.formatted(email, PASSWORD, signUpTokens.issue(email));
		MvcResult signUp = mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated())
			.andReturn();
		long id = jsonMapper.readTree(signUp.getResponse().getContentAsString()).get("id").asLong();
		Cookie cookie = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
			.andExpect(status().isOk()).andReturn().getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Guardian(id, new Cookie(AccessTokenCookie.NAME, cookie.getValue()));
	}

}
