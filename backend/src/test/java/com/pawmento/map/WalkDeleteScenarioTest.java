package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/map/memory-map-walks.md의 6. 산책 기록 삭제(#967-R6)에 있다.
// 산책·좌표·활동은 DB에 직접 넣고, 지우기와 날짜별 조회는 API로 확인한다. 서명 키는 테스트 전용 값이다
@PawmentoSpringTest
@AutoConfigureMockMvc
class WalkDeleteScenarioTest {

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

	private record Guardian(long id, Cookie cookie) {
	}

	@Test
	@DisplayName("#967-S8 끝낸 산책을 지우면 204를 받고 좌표·일시정지 구간·활동(사진 포함)·산책이 모두 없어지며 그날 목록에서 빠진다. 다른 산책은 그대로다")
	void deleteEndedWalk() throws Exception {
		Guardian me = signUpAndLogin();
		long pet = createPet(me);
		long walk = walk(pet, me.id(), true);
		long kept = walk(pet, me.id(), true);
		jdbcTemplate.update("""
				insert into walk_pause_intervals (walk_id, pause_index, paused_at, resumed_at)
				values (?, 0, now() - interval '50 minutes', now() - interval '45 minutes')
				""", walk);
		activity(walk, "PHOTO", new byte[] { 1, 2, 3 });
		activity(walk, "PHOTO", new byte[] { 4, 5, 6 });

		delete(me, walk).andExpect(status().isNoContent());

		assertThat(count("walks where id = ?", walk)).as("산책").isZero();
		assertThat(count("walk_points where walk_id = ?", walk)).as("좌표").isZero();
		assertThat(count("walk_pause_intervals where walk_id = ?", walk)).as("일시정지 구간").isZero();
		assertThat(count("walk_activities where walk_id = ?", walk)).as("활동과 사진").isZero();
		assertThat(count("walks where id = ?", kept)).as("다른 산책").isEqualTo(1);
		assertThat(count("walk_points where walk_id = ?", kept)).as("다른 산책의 좌표").isEqualTo(2);
		JsonNode list = readBody(mockMvc.perform(get("/api/v1/maps/walks").cookie(me.cookie())
			.queryParam("petId", String.valueOf(pet))
			.queryParam("date", today()))
			.andExpect(status().isOk())
			.andReturn());
		java.util.List<Long> ids = new java.util.ArrayList<>();
		for (JsonNode item : list.get("walks")) {
			ids.add(item.get("walkId").asLong());
		}
		assertThat(ids).as("그날 목록").contains(kept).doesNotContain(walk);
	}

	@Test
	@DisplayName("#967-S9 다른 회원의 산책은 403으로 지울 수 없고 그대로다. 없는 산책이나 이미 지운 산책은 404다")
	void cannotDeleteOthersOrMissing() throws Exception {
		Guardian owner = signUpAndLogin();
		Guardian other = signUpAndLogin();
		long walk = walk(createPet(owner), owner.id(), true);

		delete(other, walk).andExpect(status().isForbidden());
		assertThat(count("walks where id = ?", walk)).as("남의 산책").isEqualTo(1);
		assertThat(count("walk_points where walk_id = ?", walk)).as("남의 산책 좌표").isEqualTo(2);

		delete(owner, Long.MAX_VALUE).andExpect(status().isNotFound());
		delete(owner, walk).andExpect(status().isNoContent());
		delete(owner, walk).andExpect(status().isNotFound());
	}

	@Test
	@DisplayName("#967-S10 진행 중인 산책을 지우면 409와 끝낸 뒤 지우라는 안내를 받고 산책과 좌표는 그대로다")
	void cannotDeleteInProgress() throws Exception {
		Guardian me = signUpAndLogin();
		long walk = walk(createPet(me), me.id(), false);

		delete(me, walk).andExpect(status().isConflict())
			.andExpect(jsonPath("$.message").value("진행 중인 산책은 끝낸 뒤 지울 수 있어요."));

		assertThat(count("walks where id = ?", walk)).as("산책").isEqualTo(1);
		assertThat(count("walk_points where walk_id = ?", walk)).as("좌표").isEqualTo(2);
	}

	private ResultActions delete(Guardian guardian, long walkId) throws Exception {
		return mockMvc.perform(
				org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/v1/maps/walks/" + walkId)
					.cookie(guardian.cookie()));
	}

	// 오늘(서울) 시작한 산책 하나와 좌표 2개를 DB에 직접 넣는다. ended가 false면 방금까지 좌표가 오던 진행 중인 산책이다
	private long walk(long petId, long memberId, boolean ended) {
		long walkId = jdbcTemplate.queryForObject("""
				insert into walks (pet_id, created_by, started_at, ended_at, last_activity_at, created_at, updated_at)
				values (?, ?, now() - interval '1 minute', %s, now(), now(), now()) returning id
				""".formatted(ended ? "now()" : "null"), Long.class, petId, memberId);
		jdbcTemplate.update("""
				insert into walk_points (walk_id, latitude, longitude, recorded_at)
				values (?, 37.5, 127.0, now() - interval '50 seconds'), (?, 37.5001, 127.0001, now() - interval '40 seconds')
				""", walkId, walkId);
		return walkId;
	}

	private void activity(long walkId, String kind, byte[] photo) {
		jdbcTemplate.update("""
				insert into walk_activities (walk_id, client_id, kind, latitude, longitude, recorded_at, photo)
				values (?, ?, ?, 37.5, 127.0, now() - interval '30 seconds', ?)
				""", walkId, UUID.randomUUID(), kind, photo);
	}

	private long count(String fromWhere, long id) {
		return jdbcTemplate.queryForObject("select count(*) from " + fromWhere, Long.class, id);
	}

	private String today() {
		return java.time.LocalDate.now(java.time.ZoneId.of("Asia/Seoul")).toString();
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
