package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.map.application.port.in.StartWalkCommand;
import com.pawmento.map.application.port.in.StartWalkUseCase;
import com.pawmento.map.application.port.out.LockPetWalksPort;
import com.pawmento.map.domain.exception.GardenPetWalkException;
import com.pawmento.pet.application.port.in.ChangePetModeCommand;
import com.pawmento.pet.application.port.in.ChangePetModeUseCase;
import com.pawmento.support.LocationConsents;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/map/walk-garden-mode.md의 2·3·6절(#979-R2, R3, R6)에 있다.
// 진행 중·일시정지·중단된 산책은 DB에 직접 넣고, 모드 변경·산책 요청은 API로 확인한다. 서명 키는 테스트 전용 값이다
@PawmentoSpringTest
@AutoConfigureMockMvc
class WalkGardenModeScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String WALK_IN_PROGRESS = "산책을 끝낸 뒤 기억의 정원으로 바꿀 수 있어요.";
	private static final String GARDEN_WALK = "기억의 정원에서는 산책을 기록하지 않아요.";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private LocationConsents locationConsents;

	@Autowired
	private PetRegistrationPhotos registrationPhotos;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private LockPetWalksPort lockPetWalksPort;

	@Autowired
	private ChangePetModeUseCase changePetMode;

	@Autowired
	private StartWalkUseCase startWalk;

	@Autowired
	@Qualifier("walkActivitySchema")
	private InitializingBean walkActivitySchema;

	private record Guardian(long id, Cookie cookie) {
	}

	@Test
	@DisplayName("#979-S5 진행 중이거나 일시정지한 산책이 있으면(시작한 사람이 누구든) 기억의 정원으로 바꾸면 409이고 모드는 그대로다. 끝났거나 중단된 산책만 있으면 바뀐다")
	void cannotChangeToGardenDuringWalk() throws Exception {
		Guardian owner = signUpAndLogin();
		Guardian family = signUpAndLogin();
		long pet = createPet(owner);

		// 다른 회원(가족)이 시작한 진행 중인 산책도 같은 반려동물의 산책이다
		long walk = walk(pet, family.id(), "null", "now()");
		changeMode(owner, pet, "GARDEN").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(WALK_IN_PROGRESS));
		assertThat(mode(pet)).isEqualTo("ACTIVE");

		jdbcTemplate.update("update walks set paused_at = now() where id = ?", walk);
		changeMode(owner, pet, "GARDEN").andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value(WALK_IN_PROGRESS));

		jdbcTemplate.update("update walks set paused_at = null, last_activity_at = now() - interval '11 minutes' where id = ?", walk);
		changeMode(owner, pet, "GARDEN").andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("GARDEN"));
		changeMode(owner, pet, "ACTIVE").andExpect(status().isOk());

		jdbcTemplate.update("update walks set ended_at = now(), last_activity_at = now() where id = ?", walk);
		changeMode(owner, pet, "GARDEN").andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("GARDEN"));
	}

	@Test
	@DisplayName("#979-S6 [동시성] 기억의 정원 전환이 산책 잠금을 잡은 채 커밋 전이면 산책 시작은 기다리고, 전환이 커밋된 뒤 409로 거절된다")
	void startWaitsForModeChangeAndIsRefused() throws Exception {
		Guardian owner = signUpAndLogin();
		long pet = createPet(owner);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		// 모드 변경 스레드가 잠금을 잡은 직후에만 멈춘다. 산책 시작 스레드는 실제 잠금에서 기다린다
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			if (Thread.currentThread().getName().startsWith("mode-change")) {
				locked.countDown();
				assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
			}
			return result;
		}).when(lockPetWalksPort).lock(anyLong());

		ExecutorService modePool = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "mode-change"));
		ExecutorService startPool = Executors.newSingleThreadExecutor();
		try {
			Future<?> change = modePool.submit(() -> changePetMode.changeMode(new ChangePetModeCommand(owner.id(), pet, "GARDEN")));
			assertThat(locked.await(15, TimeUnit.SECONDS)).isTrue();
			Future<?> start = startPool.submit(() -> startWalk.start(new StartWalkCommand(owner.id(), pet)));
			assertThatThrownBy(() -> start.get(500, TimeUnit.MILLISECONDS)).as("전환이 잠금을 쥔 동안 시작은 기다린다")
				.isInstanceOf(TimeoutException.class);
			release.countDown();
			change.get(15, TimeUnit.SECONDS);
			assertThatThrownBy(() -> start.get(15, TimeUnit.SECONDS)).hasCauseInstanceOf(GardenPetWalkException.class);
		}
		finally {
			release.countDown();
			modePool.shutdownNow();
			startPool.shutdownNow();
			reset(lockPetWalksPort);
		}
		assertThat(mode(pet)).isEqualTo("GARDEN");
		assertThat(count("walks where pet_id = ?", pet)).as("정원 반려동물의 산책").isZero();
	}

	@Test
	@DisplayName("#979-S7 기억의 정원 반려동물로는 산책 시작·좌표·사진 저장이 409이고 저장되지 않는다. 전환 전부터 열려 있던 산책은 끝낼 수 있다")
	void gardenPetCannotRecordWalk() throws Exception {
		Guardian owner = signUpAndLogin();
		long pet = createPet(owner);
		// 이 계획 전에 열린 채 기억의 정원으로 바뀐 산책을 흉내 낸다. 지금은 전환이 막히므로 DB로 만든다
		long walk = walk(pet, owner.id(), "null", "now()");
		jdbcTemplate.update("update pets set mode = 'GARDEN' where id = ?", pet);

		mockMvc.perform(authorized(post("/api/v1/maps/walks"), owner).contentType(MediaType.APPLICATION_JSON)
				.content("{\"petId\":" + pet + "}"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(GARDEN_WALK));
		mockMvc.perform(authorized(post("/api/v1/maps/walks/" + walk + "/points"), owner)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"points\":[{\"latitude\":37.5002,\"longitude\":127.0002,\"recordedAt\":\"%s\"}]}"
					.formatted(java.time.Instant.now())))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(GARDEN_WALK));
		activity(owner, walk, "PHOTO").andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(GARDEN_WALK));

		assertThat(count("walks where pet_id = ?", pet)).as("새 산책").isEqualTo(1);
		assertThat(count("walk_points where walk_id = ?", walk)).as("좌표").isEqualTo(2);
		assertThat(count("walk_activities where walk_id = ?", walk)).as("사진").isZero();

		mockMvc.perform(authorized(post("/api/v1/maps/walks/" + walk + "/end"), owner)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#979-S8 일반 모드 때 남긴 산책은 기억의 정원에서도 목록·경로·사진을 그대로 보고 지울 수 있다")
	void gardenPetKeepsPastWalks() throws Exception {
		Guardian owner = signUpAndLogin();
		long pet = createPet(owner);
		long walk = walk(pet, owner.id(), "now()", "now()");
		UUID photo = UUID.randomUUID();
		jdbcTemplate.update("""
				insert into walk_activities (walk_id, client_id, kind, latitude, longitude, recorded_at, photo)
				values (?, ?, 'PHOTO', 37.5, 127.0, now() - interval '30 seconds', ?)
				""", walk, photo, new byte[] { 1, 2, 3 });
		changeMode(owner, pet, "GARDEN").andExpect(status().isOk());

		JsonNode list = readBody(mockMvc.perform(authorized(get("/api/v1/maps/walks"), owner)
				.queryParam("petId", String.valueOf(pet))
				.queryParam("date", java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).toString()))
			.andExpect(status().isOk()).andReturn());
		assertThat(list.get("walks").get(0).get("walkId").asLong()).isEqualTo(walk);
		mockMvc.perform(authorized(get("/api/v1/maps/walks/" + walk + "/activities"), owner))
			.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
		mockMvc.perform(authorized(get("/api/v1/maps/walks/" + walk + "/activities/" + photo + "/photo"), owner))
			.andExpect(status().isOk());

		mockMvc.perform(authorized(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
				.delete("/api/v1/maps/walks/" + walk), owner)).andExpect(status().isNoContent());
	}

	@Test
	@DisplayName("#979-S14 산책 활동으로 배변·소변을 보내면 400이고 저장되지 않는다. 사진은 저장된다")
	void onlyPhotoActivities() throws Exception {
		Guardian owner = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id(), "null", "now()");

		activity(owner, walk, "STOOL").andExpect(status().isBadRequest());
		activity(owner, walk, "URINE").andExpect(status().isBadRequest());
		assertThat(count("walk_activities where walk_id = ?", walk)).isZero();

		activity(owner, walk, "PHOTO").andExpect(status().isNoContent());
		assertThat(count("walk_activities where walk_id = ?", walk)).isEqualTo(1);
	}

	@Test
	@DisplayName("#979-S15 서버가 시작되면 남아 있던 배변·소변 활동을 지우고 사진은 남기며, 이후 kind는 사진만 받는다. 그 산책의 활동 조회는 사진만 돌려준다")
	void removesStoolAndUrineOnStartup() throws Exception {
		Guardian owner = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id(), "now()", "now()");
		// 예전 DB를 흉내 낸다. 배변·소변을 받던 제약으로 되돌리고 행을 넣는다
		jdbcTemplate.execute("alter table walk_activities drop constraint if exists ck_walk_activities_kind_v2");
		for (String kind : new String[] { "STOOL", "URINE", "PHOTO" }) {
			jdbcTemplate.update("""
					insert into walk_activities (walk_id, client_id, kind, latitude, longitude, recorded_at)
					values (?, ?, ?, 37.5, 127.0, now() - interval '30 seconds')
					""", walk, UUID.randomUUID(), kind);
		}

		walkActivitySchema.afterPropertiesSet();

		assertThat(jdbcTemplate.queryForList("select kind from walk_activities where walk_id = ?", String.class, walk))
			.containsExactly("PHOTO");
		mockMvc.perform(authorized(get("/api/v1/maps/walks/" + walk + "/activities"), owner))
			.andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
			.andExpect(jsonPath("$[0].kind").value("PHOTO"));
		assertThatThrownBy(() -> jdbcTemplate.update("""
				insert into walk_activities (walk_id, client_id, kind, latitude, longitude, recorded_at)
				values (?, ?, 'STOOL', 37.5, 127.0, now())
				""", walk, UUID.randomUUID())).as("사진만 받는 제약").isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
	}

	private ResultActions changeMode(Guardian guardian, long petId, String mode) throws Exception {
		return mockMvc.perform(patch("/api/v1/pets/{petId}/mode", petId).cookie(guardian.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"mode\":\"" + mode + "\"}"));
	}

	private ResultActions activity(Guardian guardian, long walkId, String kind) throws Exception {
		return mockMvc.perform(authorized(post("/api/v1/maps/walks/" + walkId + "/activities"), guardian)
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"id\":\"%s\",\"kind\":\"%s\",\"latitude\":37.5,\"longitude\":127.0,\"recordedAt\":\"%s\"}"
				.formatted(UUID.randomUUID(), kind, java.time.Instant.now())));
	}

	private MockHttpServletRequestBuilder authorized(MockHttpServletRequestBuilder request, Guardian guardian) {
		return request.cookie(guardian.cookie());
	}

	// 1분 전에 시작한 산책 하나와 좌표 2개를 넣는다. endedAt이 "null"이면 끝나지 않은 산책이다
	private long walk(long petId, long memberId, String endedAt, String lastActivityAt) {
		long walkId = jdbcTemplate.queryForObject("""
				insert into walks (pet_id, created_by, started_at, ended_at, last_activity_at, created_at, updated_at)
				values (?, ?, now() - interval '1 minute', %s, %s, now(), now()) returning id
				""".formatted(endedAt, lastActivityAt), Long.class, petId, memberId);
		jdbcTemplate.update("""
				insert into walk_points (walk_id, latitude, longitude, recorded_at)
				values (?, 37.5, 127.0, now() - interval '50 seconds'), (?, 37.5001, 127.0001, now() - interval '40 seconds')
				""", walkId, walkId);
		return walkId;
	}

	private String mode(long petId) {
		return jdbcTemplate.queryForObject("select mode from pets where id = ?", String.class, petId);
	}

	private long count(String fromWhere, long id) {
		return jdbcTemplate.queryForObject("select count(*) from " + fromWhere, Long.class, id);
	}

	private long createPet(Guardian guardian) throws Exception {
		MvcResult created = mockMvc
			.perform(post("/api/v1/pets").cookie(guardian.cookie())
				.contentType(MediaType.APPLICATION_JSON)
				.content(registrationPhotos.addTo("{\"name\":\"콩이\",\"species\":\"DOG\"}", guardian.id())))
			.andExpect(status().isCreated())
			.andReturn();
		return readBody(created).get("petId").asLong();
	}

	private Guardian signUpAndLogin() throws Exception {
		String email = "guardian-" + UUID.randomUUID() + "@example.com";
		String body = "{\"email\":\"%s\",\"password\":\"%s\",\"nickname\":\"보호자\",\"verificationToken\":\"%s\"}"
			.formatted(email, PASSWORD, signUpTokens.issue(email));
		MvcResult signUp = mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated())
			.andReturn();
		long id = readBody(signUp).get("id").asLong();
		locationConsents.agree(id);
		ResultActions login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)));
		Cookie cookie = login.andExpect(status().isOk()).andReturn().getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Guardian(id, new Cookie(AccessTokenCookie.NAME, cookie.getValue()));
	}

	private JsonNode readBody(MvcResult result) throws Exception {
		return jsonMapper.readTree(result.getResponse().getContentAsString());
	}

}
