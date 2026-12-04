package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.support.LocationConsents;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/member/signup-consent.md의 #506-S15(동의 없이 위치 기능)에 있다.
// 산책 API를 요청으로 불러 403 응답 코드와 저장되지 않은 것을 확인한다. 철회와 산책 시작이 겹치는 경우는 WalkStartPointsRaceTest가 본다.
// 서명 키는 테스트 전용 값이다. 실제 환경의 키로 쓰지 않는다
@Import(TestcontainersConfiguration.class)
// 산책 동의 확인 스위치를 켜고 확인한다. 기본(꺼짐)일 때는 WalkStartEndScenarioTest가 본다
@SpringBootTest(properties = { "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.map.walk-location-consent.enabled=true" })
@AutoConfigureMockMvc
class WalkLocationConsentScenarioTest {

	private static final String PASSWORD = "correct-password";

	private final JsonMapper jsonMapper = JsonMapper.builder().build();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private LocationConsents locationConsents;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	private record Guardian(long id, Cookie cookie) {
	}

	@Test
	@DisplayName("#506-S15 위치정보에 동의하지 않은 회원이 산책을 시작하면 403 LOCATION_CONSENT_REQUIRED이고 산책이 저장되지 않는다")
	void startWithoutConsent() throws Exception {
		Guardian me = signUpAndLogin(false);
		long pet = createPet(me);

		startWalk(me, pet).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("LOCATION_CONSENT_REQUIRED"));

		assertThat(walkCountOf(me)).isZero();
	}

	@Test
	@DisplayName("#506-S15 위치정보 이용약관이 개정돼 동의 버전이 옛 버전이 되면, 진행 중인 산책에 좌표를 보내도 403 LOCATION_CONSENT_REQUIRED이고 좌표가 저장되지 않는다")
	void pointsWithOutdatedConsent() throws Exception {
		Guardian me = signUpAndLogin(true);
		long walk = startedWalk(me, createPet(me));
		// 약관이 개정된 것처럼 동의한 버전을 지금 버전보다 낮춘다
		jdbcTemplate.update("update member set location_consent_version = 0 where id = ?", me.id());

		addPoint(me, walk).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("LOCATION_CONSENT_REQUIRED"));

		assertThat(pointCount(walk)).isZero();
	}

	@Test
	@DisplayName("#506-S15 위치정보 동의를 철회하면 그 뒤의 산책 시작과 진행 중인 산책의 좌표 보내기가 403 LOCATION_CONSENT_REQUIRED이고 새로 저장되지 않는다")
	void blockedAfterRevoke() throws Exception {
		Guardian me = signUpAndLogin(true);
		long pet = createPet(me);
		long walk = startedWalk(me, pet);
		addPoint(me, walk).andExpect(status().isNoContent());

		mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(me.cookie()))
			.andExpect(status().isNoContent());

		addPoint(me, walk).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("LOCATION_CONSENT_REQUIRED"));
		startWalk(me, createPet(me)).andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("LOCATION_CONSENT_REQUIRED"));
		// 철회 전에 남긴 산책·좌표의 파기는 #597의 전체 철회 작업이 맡는다. 여기서는 새로 쌓이지 않는 것만 본다
		assertThat(pointCount(walk)).as("철회 뒤 좌표").isEqualTo(1);
		assertThat(walkCountOf(me)).as("철회 뒤 산책").isEqualTo(1);
	}

	private Guardian signUpAndLogin(boolean locationConsent) throws Exception {
		String email = "guardian-" + UUID.randomUUID() + "@example.com";
		String body = "{\"email\":\"%s\",\"password\":\"%s\",\"nickname\":\"보호자\",\"verificationToken\":\"%s\"}"
			.formatted(email, PASSWORD, signUpTokens.issue(email));
		MvcResult signUp = mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isCreated())
			.andReturn();
		long id = readBody(signUp).get("id").asLong();
		if (locationConsent) {
			locationConsents.agree(id);
		}
		Cookie cookie = mockMvc
			.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Guardian(id, new Cookie(AccessTokenCookie.NAME, cookie.getValue()));
	}

	private long createPet(Guardian guardian) throws Exception {
		MvcResult created = mockMvc
			.perform(post("/api/v1/pets").cookie(guardian.cookie())
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"콩이\",\"species\":\"DOG\"}"))
			.andExpect(status().isCreated())
			.andReturn();
		return readBody(created).get("petId").asLong();
	}

	private ResultActions startWalk(Guardian guardian, long petId) throws Exception {
		return mockMvc.perform(post("/api/v1/maps/walks").cookie(guardian.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"petId\":%d}".formatted(petId)));
	}

	private long startedWalk(Guardian guardian, long petId) throws Exception {
		return readBody(startWalk(guardian, petId).andExpect(status().isCreated()).andReturn()).get("walkId").asLong();
	}

	private ResultActions addPoint(Guardian guardian, long walkId) throws Exception {
		String point = "{\"latitude\":37.5,\"longitude\":127.0,\"recordedAt\":\"%s\"}".formatted(Instant.now());
		return mockMvc.perform(post("/api/v1/maps/walks/" + walkId + "/points").cookie(guardian.cookie())
			.contentType(MediaType.APPLICATION_JSON)
			.content("{\"points\":[" + point + "]}"));
	}

	private int walkCountOf(Guardian guardian) {
		return jdbcTemplate.queryForObject("select count(*) from walks where created_by = ?", Integer.class,
				guardian.id());
	}

	private int pointCount(long walkId) {
		return jdbcTemplate.queryForObject("select count(*) from walk_points where walk_id = ?", Integer.class, walkId);
	}

	private JsonNode readBody(MvcResult result) throws Exception {
		return jsonMapper.readTree(result.getResponse().getContentAsString());
	}

}
