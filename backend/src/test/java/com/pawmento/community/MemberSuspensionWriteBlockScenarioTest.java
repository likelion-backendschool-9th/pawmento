package com.pawmento.community;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;

import jakarta.servlet.http.Cookie;

// 정지 중 쓰기 제한 (#1017-R3). 정지 행은 DB에 직접 넣는다. 정지 API와 메일은 AdminMemberSuspensionScenarioTest가 본다
@PawmentoSpringTest
@AutoConfigureMockMvc
class MemberSuspensionWriteBlockScenarioTest {

	private static final String POSTS = "/api/v1/posts";
	private static final String PASSWORD = "correct-password";
	private static final String POST_BODY = """
		{"category":"CARE","title":"콩이 돌봄 이야기","body":"본문"}
		""";
	private static final DateTimeFormatter KST = DateTimeFormatter.ofPattern("yyyy.MM.dd HH:mm")
		.withZone(ZoneId.of("Asia/Seoul"));

	@TempDir
	static Path storage;

	@DynamicPropertySource
	static void properties(DynamicPropertyRegistry registry) {
		registry.add("pawmento.media.root", storage::toString);
	}

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired SignUpMemberUseCase signUp;
	@Autowired SignUpTokens signUpTokens;
	@Autowired PetRegistrationPhotos pets;
	@Autowired TestClock clock;

	@Test
	@DisplayName("#1017-S2 정지 중인 회원의 글·댓글 쓰기와 고치기, 좋아요, 신고는 403 MEMBER_SUSPENDED이고 아무것도 생기거나 바뀌지 않는다. 반려동물이 없으면 PET_REQUIRED다")
	void suspendedWritesAreBlocked() throws Exception {
		Member a = login("정지 회원");
		Member b = login("다른 회원");
		pets.createReadyPet(a.id(), "콩이", "DOG", null);
		pets.createReadyPet(b.id(), "보리", "DOG", null);
		long p = createPost(a);
		long c = createComment(a, p);
		long q = createPost(b);
		Instant endsAt = suspend(a.id(), Duration.ofDays(7));

		expectSuspended(mvc.perform(json(post(POSTS), a, POST_BODY)), endsAt);
		expectSuspended(mvc.perform(json(put(POSTS + "/" + p), a, """
			{"category":"CARE","title":"고친 제목","body":"고친 본문"}
			""")), endsAt);
		expectSuspended(mvc.perform(json(post(POSTS + "/" + q + "/comments"), a, "{\"body\":\"새 댓글\"}")), endsAt);
		expectSuspended(mvc.perform(json(put(POSTS + "/" + p + "/comments/" + c), a, "{\"body\":\"고친 댓글\"}")), endsAt);
		expectSuspended(mvc.perform(put(POSTS + "/" + q + "/like").cookie(a.cookie())), endsAt);
		expectSuspended(mvc.perform(json(post("/api/v1/reports"), a, """
			{"targetType":"POST","targetId":%d,"reasonType":"SPAM"}""".formatted(q))), endsAt);
		// 신고는 대상 확인보다 먼저 정지를 본다
		expectSuspended(mvc.perform(json(post("/api/v1/reports"), a, """
			{"targetType":"POST","targetId":999999999,"reasonType":"SPAM"}""")), endsAt);

		assertThat(count("select count(*) from posts where author_id = ?", a.id())).isEqualTo(1);
		assertThat(jdbc.queryForObject("select title from posts where id = ?", String.class, p))
			.isEqualTo("콩이 돌봄 이야기");
		assertThat(count("select count(*) from comments where author_id = ?", a.id())).isEqualTo(1);
		assertThat(jdbc.queryForObject("select body from comments where id = ?", String.class, c)).isEqualTo("토닥토닥");
		assertThat(count("select count(*) from post_likes where member_id = ?", a.id())).isZero();
		assertThat(count("select count(*) from reports where reporter_id = ?", a.id())).isZero();

		Member noPet = login("반려동물 없는 정지 회원");
		suspend(noPet.id(), Duration.ofDays(7));
		mvc.perform(json(post(POSTS), noPet, POST_BODY))
			.andExpect(result -> assertThat(result.getResponse().getStatus()).isEqualTo(403))
			.andExpect(jsonPath("$.code").value("PET_REQUIRED"));
	}

	@Test
	@DisplayName("#1017-S3 정지 중에도 로그인, 커뮤니티 읽기, 자기 글·댓글 지우기, 좋아요 취소, 북마크, 문의하기는 된다")
	void suspendedMemberKeepsOtherFeatures() throws Exception {
		String email = "suspension-" + UUID.randomUUID() + "@example.com";
		Member a = login("정지 회원", email);
		Member b = login("다른 회원");
		pets.createReadyPet(a.id(), "콩이", "DOG", null);
		pets.createReadyPet(b.id(), "보리", "DOG", null);
		long p = createPost(a);
		long q = createPost(b);
		long c = createComment(a, q);
		expectStatus(mvc.perform(put(POSTS + "/" + q + "/like").cookie(a.cookie())), 200);
		suspend(a.id(), Duration.ofDays(7));

		Member again = loginWith(a.id(), email);
		expectStatus(mvc.perform(get(POSTS + "?category=CARE").cookie(again.cookie())), 200);
		expectStatus(mvc.perform(get(POSTS + "/" + q).cookie(again.cookie())), 200);
		expectStatus(mvc.perform(get(POSTS + "/" + q + "/comments").cookie(again.cookie())), 200);
		expectStatus(mvc.perform(delete(POSTS + "/" + q + "/like").cookie(again.cookie())), 200);
		expectStatus(mvc.perform(put(POSTS + "/" + q + "/bookmark").cookie(again.cookie())), 200);
		expectStatus(mvc.perform(delete(POSTS + "/" + q + "/comments/" + c).cookie(again.cookie())), 204);
		expectStatus(mvc.perform(delete(POSTS + "/" + p).cookie(again.cookie())), 204);
		expectStatus(mvc.perform(json(post("/api/v1/inquiries"), again, """
			{"category":"ACCOUNT","title":"정지 이의 신청","content":"광고 글을 올린 적이 없어요"}
			""")), 201);
		assertThat(count("select count(*) from post_likes where member_id = ?", a.id())).isZero();
	}

	@Test
	@DisplayName("#1017-S4 끝나는 시각이 지나면 따로 처리하지 않아도 다시 쓸 수 있고 정지 행은 바뀌지 않는다")
	void expiredSuspensionDoesNotBlock() throws Exception {
		Member a = login("정지 회원");
		pets.createReadyPet(a.id(), "콩이", "DOG", null);
		// 로그인 토큰이 만료되지 않도록 짧은 정지로 시계를 조금만 옮긴다
		Instant endsAt = suspend(a.id(), Duration.ofMinutes(10));
		expectSuspended(mvc.perform(json(post(POSTS), a, POST_BODY)), endsAt);

		clock.setInstant(endsAt.plusSeconds(1));
		expectStatus(mvc.perform(json(post(POSTS), a, POST_BODY)), 201);
		var row = jdbc.queryForMap("select ends_at, lifted_at from member_suspension where member_id = ?", a.id());
		assertThat(((Timestamp) row.get("ends_at")).toInstant()).isEqualTo(endsAt);
		assertThat(row.get("lifted_at")).isNull();
	}

	@Test
	@DisplayName("#1017-S5 정지 중 403을 받은 세션으로, 관리자가 해제한 직후 다시 로그인하지 않고 글을 쓸 수 있다 (PR #1068 리뷰)")
	void liftRestoresWritesInSameSession() throws Exception {
		Member a = login("정지 회원");
		pets.createReadyPet(a.id(), "콩이", "DOG", null);
		Instant endsAt = suspend(a.id(), Duration.ofDays(7));
		expectSuspended(mvc.perform(json(post(POSTS), a, POST_BODY)), endsAt);

		var suspension = jdbc.queryForMap("select id, suspended_by from member_suspension where member_id = ?", a.id());
		long adminId = ((Number) suspension.get("suspended_by")).longValue();
		jdbc.update("update member set role = 'ADMIN' where id = ?", adminId);
		expectStatus(mvc.perform(post("/api/v1/admin/members/suspensions/lift")
			.with(jwt().jwt(j -> j.subject(String.valueOf(adminId)).claim("role", "ADMIN"))
				.authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
			.contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"memberId":"%d","suspensionId":"%s","reason":"오신고 확인"}
				""".formatted(a.id(), suspension.get("id")))), 200);

		expectStatus(mvc.perform(json(post(POSTS), a, POST_BODY)), 201);
	}

	// 지금부터 duration 동안의 정지를 넣고 끝나는 시각을 돌려준다. 문구는 분까지만 보이므로 분 단위로 맞춘다
	private Instant suspend(long memberId, Duration duration) {
		Instant startsAt = Instant.now().truncatedTo(ChronoUnit.MINUTES).minus(Duration.ofMinutes(1));
		Instant endsAt = startsAt.plus(duration);
		Long adminId = signUp.signUp(signUpTokens.command("admin-" + UUID.randomUUID() + "@example.com", PASSWORD,
			"정지 처리자")).id();
		jdbc.update("""
			insert into member_suspension (member_id, starts_at, ends_at, reason, suspended_by, created_at)
			values (?, ?, ?, '광고 글 반복 게시', ?, ?)
			""", memberId, Timestamp.from(startsAt), Timestamp.from(endsAt), adminId, Timestamp.from(startsAt));
		return endsAt;
	}

	private Member login(String nickname) throws Exception {
		return login(nickname, "suspension-" + UUID.randomUUID() + "@example.com");
	}

	private Member login(String nickname, String email) throws Exception {
		long id = signUp.signUp(signUpTokens.command(email, PASSWORD, nickname)).id();
		return loginWith(id, email);
	}

	private Member loginWith(long id, String email) throws Exception {
		var login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("""
				{"email":"%s","password":"%s"}
				""".formatted(email, PASSWORD))).andReturn();
		assertThat(login.getResponse().getStatus()).isEqualTo(200);
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Member(id, cookie);
	}

	private long createPost(Member author) throws Exception {
		var response = expectStatus(mvc.perform(json(post(POSTS), author, POST_BODY)), 201).andReturn().getResponse();
		return ((Number) JsonPath.read(response.getContentAsString(), "$.postId")).longValue();
	}

	private long createComment(Member author, long postId) throws Exception {
		var response = expectStatus(mvc.perform(json(post(POSTS + "/" + postId + "/comments"), author,
			"{\"body\":\"토닥토닥\"}")), 201).andReturn().getResponse();
		return ((Number) JsonPath.read(response.getContentAsString(), "$.commentId")).longValue();
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Member member,
			String body) {
		return request.cookie(member.cookie()).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static void expectSuspended(ResultActions result, Instant endsAt) throws Exception {
		String message = "이용이 제한된 계정이라 " + KST.format(endsAt) + "까지 글·댓글·좋아요·신고를 할 수 없어요. "
			+ "사유: 광고 글 반복 게시. 이의가 있으면 문의하기나 문의 이메일(pawmentoteam@gmail.com)로 알려 주세요.";
		expectStatus(result, 403).andExpect(jsonPath("$.code").value("MEMBER_SUSPENDED"))
			.andExpect(jsonPath("$.message").value(message));
	}

	private static ResultActions expectStatus(ResultActions result, int status) throws Exception {
		return result.andExpect(actual -> {
			var request = actual.getRequest();
			assertThat(actual.getResponse().getStatus())
				.as("%s %s: %s", request.getMethod(), request.getRequestURI(), actual.getResponse().getContentAsString())
				.isEqualTo(status);
		});
	}

	private long count(String sql, long memberId) {
		return jdbc.queryForObject(sql, Long.class, memberId);
	}

	private record Member(long id, Cookie cookie) {
	}
}
