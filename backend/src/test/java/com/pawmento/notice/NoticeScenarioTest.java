package com.pawmento.notice;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;

import jakarta.servlet.http.Cookie;

// 공지사항 백엔드 (docs/notice/notice.md #1065-R1~R5, 작업 순서 1).
// 목록은 모든 공지를 읽으므로 테스트마다 notice 테이블을 비우고 시작한다. 이 테이블은 이 테스트만 쓴다
@PawmentoSpringTest
@AutoConfigureMockMvc
class NoticeScenarioTest {
	private static final String ADMIN = "/api/v1/admin/notices";
	private static final String MEMBER = "/api/v1/notices";
	private static final String CONFLICT = "다른 관리자가 먼저 바꿨어요. 최신 공지를 불러와 주세요.";
	private static final String NOT_FOUND = "이미 지워졌거나 없는 공지예요.";
	private static final String DENIED = "관리자만 공지를 쓰고 고치고 지울 수 있어요.";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;

	@BeforeEach
	void clearNotices() {
		jdbc.update("delete from notice");
	}

	@Test
	@DisplayName("#1065-S1 관리자가 공지를 쓰면 201이고 관리자·회원 목록 맨 위에 줄바꿈 그대로 보이며, 회원 응답에는 관리자 ID와 version이 없다")
	void writeAndMemberSeesIt() throws Exception {
		long x = member("ADMIN");
		Cookie admin = cookie(x, MemberRole.ADMIN);
		Cookie user = cookie(member("USER"), MemberRole.USER);
		write(admin, "먼저 쓴 공지", "먼저 쓴 내용");

		Map<String, Object> created = json(call(json(post(ADMIN), admin,
				body("  점검 안내 ", "\n첫 문단이에요.\n\n둘째 문단이에요.  ")), 201));
		assertThat(created).containsOnlyKeys("noticeId", "title", "body", "createdAt", "createdBy", "updatedAt",
				"updatedBy", "version");
		assertThat(created).containsEntry("title", "점검 안내").containsEntry("body", "첫 문단이에요.\n\n둘째 문단이에요.")
				.containsEntry("createdBy", (int) x).containsEntry("updatedAt", null).containsEntry("updatedBy", null)
				.containsEntry("version", 0);

		Map<String, Object> adminList = json(call(get(ADMIN).cookie(admin), 200));
		assertThat(JsonPath.<List<String>>read(adminList, "$.items[*].title")).containsExactly("점검 안내", "먼저 쓴 공지");
		assertThat(adminList).containsEntry("page", 0).containsEntry("size", 20).containsEntry("totalElements", 2)
				.containsEntry("totalPages", 1);

		Map<String, Object> memberList = json(call(get(MEMBER).cookie(user), 200));
		List<Map<String, Object>> items = JsonPath.read(memberList, "$.items");
		assertThat(items).extracting(item -> item.get("title")).containsExactly("점검 안내", "먼저 쓴 공지");
		assertThat(items.get(0)).containsOnlyKeys("noticeId", "title", "body", "createdAt", "updatedAt")
				.containsEntry("noticeId", created.get("noticeId"))
				.containsEntry("body", "첫 문단이에요.\n\n둘째 문단이에요.")
				.containsEntry("createdAt", created.get("createdAt"));
		assertThat(memberList).containsOnlyKeys("items", "nextCursor").containsEntry("nextCursor", null);
	}

	@Test
	@DisplayName("#1065-S2 고치면 200이고 version이 오르며 순서는 그대로다. 지우면 204이고 두 목록에서 사라지며, 지운 공지를 고치거나 지우면 404다")
	void editAndDelete() throws Exception {
		long x = member("ADMIN");
		Cookie admin = cookie(x, MemberRole.ADMIN);
		Cookie user = cookie(member("USER"), MemberRole.USER);
		Map<String, Object> notice = write(admin, "점검 안내", "처음 내용");
		long id = id(notice);
		write(admin, "나중 공지", "나중 내용");

		Map<String, Object> edited = json(call(json(put(ADMIN + "/" + id), admin, edit("점검 안내", "고친 내용", 0)), 200));
		assertThat(edited).containsEntry("body", "고친 내용").containsEntry("version", 1)
				.containsEntry("createdAt", notice.get("createdAt")).containsEntry("createdBy", (int) x)
				.containsEntry("updatedBy", (int) x);
		assertThat(edited.get("updatedAt")).isNotNull();

		List<Map<String, Object>> items = JsonPath.read(json(call(get(MEMBER).cookie(user), 200)), "$.items");
		assertThat(items).extracting(item -> item.get("title")).containsExactly("나중 공지", "점검 안내");
		assertThat(items.get(1)).containsEntry("body", "고친 내용").containsEntry("updatedAt", edited.get("updatedAt"));

		// 같은 제목·내용으로 고쳐도 성공이다
		assertThat(json(call(json(put(ADMIN + "/" + id), admin, edit("점검 안내", "고친 내용", 1)), 200)))
				.containsEntry("version", 2);

		call(delete(ADMIN + "/" + id + "?version=2").cookie(admin), 204);
		assertThat(JsonPath.<List<String>>read(json(call(get(ADMIN).cookie(admin), 200)), "$.items[*].title"))
				.containsExactly("나중 공지");
		assertThat(JsonPath.<List<String>>read(json(call(get(MEMBER).cookie(user), 200)), "$.items[*].title"))
				.containsExactly("나중 공지");
		assertThat(json(call(json(put(ADMIN + "/" + id), admin, edit("다시", "다시", 2)), 404)))
				.containsEntry("message", NOT_FOUND);
		assertThat(json(call(delete(ADMIN + "/" + id + "?version=2").cookie(admin), 404)))
				.containsEntry("message", NOT_FOUND);
		assertThat(json(call(get(ADMIN + "/" + id).cookie(admin), 404))).containsEntry("message", NOT_FOUND);
	}

	@Test
	@DisplayName("#1065-S3 공백 제목, 101자 제목, 3,001자 내용, NUL, 받지 않는 키는 400이고 공지가 생기지 않는다. 100자 제목과 3,000자 내용은 저장된다")
	void invalidInputIsRejected() throws Exception {
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		Map<String, String> invalid = Map.ofEntries(
				Map.entry(body("   ", "내용"), "제목은 1~100자로 입력해 주세요."),
				Map.entry(body("😀".repeat(101), "내용"), "제목은 1~100자로 입력해 주세요."),
				Map.entry(body("제목", "가".repeat(3001)), "내용은 1~3,000자로 입력해 주세요."),
				Map.entry(body("제목", " \n "), "내용은 1~3,000자로 입력해 주세요."),
				Map.entry("{\"body\":\"내용\"}", "제목은 1~100자로 입력해 주세요."),
				Map.entry(body("제목", "내용\\u0000"), "쓸 수 없는 문자가 있어요."),
				Map.entry(body("제목", "내용\\ud800"), "쓸 수 없는 문자가 있어요."));
		for (var entry : invalid.entrySet()) {
			assertThat(json(call(json(post(ADMIN), admin, entry.getKey()), 400))).as("body=%s", entry.getKey())
					.containsEntry("code", "VALIDATION").containsEntry("message", entry.getValue());
		}
		for (String body : new String[] {"{\"title\":\"제목\",\"body\":\"내용\",\"pinned\":true}",
				"{\"title\":1,\"body\":\"내용\"}", "[]", "{\"title\":"}) {
			assertThat(json(call(json(post(ADMIN), admin, body), 400))).as("body=%s", body)
					.containsEntry("code", "VALIDATION");
		}
		assertThat(count()).isZero();

		Map<String, Object> longest = write(admin, "😀".repeat(100), "가".repeat(3000));
		long id = id(longest);
		// 고치기도 같은 규칙이고, 실패하면 공지는 그대로다
		assertThat(json(call(json(put(ADMIN + "/" + id), admin, edit("제목", "가".repeat(3001), 0)), 400)))
				.containsEntry("message", "내용은 1~3,000자로 입력해 주세요.");
		for (String version : new String[] {"", ",\"version\":null", ",\"version\":-1", ",\"version\":0.5",
				",\"version\":1.0", ",\"version\":\"0\"", ",\"version\":99999999999999999999", ",\"version\":[0]"}) {
			String body = "{\"title\":\"제목\",\"body\":\"내용\"" + version + "}";
			assertThat(json(call(json(put(ADMIN + "/" + id), admin, body), 400))).as("body=%s", body)
					.containsEntry("code", "VALIDATION").containsEntry("message", "version은 0 이상의 정수여야 해요.");
		}
		for (String query : new String[] {"", "?version=", "?version=-1", "?version=a", "?version=0&version=0"}) {
			assertThat(json(call(delete(ADMIN + "/" + id + query).cookie(admin), 400))).as("query=%s", query)
					.containsEntry("message", "version은 0 이상의 정수여야 해요.");
		}
		for (String bad : new String[] {"0", "-1", "abc", "99999999999999999999"}) {
			assertThat(json(call(get(ADMIN + "/" + bad).cookie(admin), 400))).as("id=%s", bad)
					.containsEntry("message", "noticeId는 양의 정수 공지 ID여야 해요.");
		}
		for (String query : new String[] {"?page=-1", "?page=a", "?page=", "?page=107374183"}) {
			assertThat(json(call(get(ADMIN + query).cookie(admin), 400))).as("query=%s", query)
					.containsEntry("message", "page는 0 이상 107374182 이하의 정수여야 해요.");
		}
		assertThat(json(call(get(ADMIN + "/" + id).cookie(admin), 200))).containsEntry("version", 0)
				.containsEntry("body", "가".repeat(3000));
		assertThat(count()).isEqualTo(1);
	}

	@Test
	@DisplayName("#1065-S4 두 관리자가 같은 공지를 바꾸면 이전 version의 고치기·지우기는 409이고, 한 건 조회로 최신 version을 읽으면 지울 수 있다")
	void conflictingAdmins() throws Exception {
		Cookie x = cookie(member("ADMIN"), MemberRole.ADMIN);
		Cookie y = cookie(member("ADMIN"), MemberRole.ADMIN);
		long id = id(write(x, "점검 안내", "처음 내용"));

		call(json(put(ADMIN + "/" + id), x, edit("점검 안내", "X가 고친 내용", 0)), 200);
		assertThat(json(call(json(put(ADMIN + "/" + id), y, edit("점검 안내", "Y가 고친 내용", 0)), 409)))
				.containsEntry("code", "CONFLICT").containsEntry("message", CONFLICT);
		assertThat(json(call(delete(ADMIN + "/" + id + "?version=0").cookie(y), 409)))
				.containsEntry("message", CONFLICT);

		// 그 사이 새 공지 20개가 생겨 첫 페이지에서 밀려나도 ID로 최신 상태를 읽는다
		for (int i = 0; i < 20; i++) write(x, "새 공지 " + i, "내용");
		assertThat(JsonPath.<List<Object>>read(json(call(get(ADMIN).cookie(y), 200)), "$.items[*].noticeId"))
				.doesNotContain((int) id);
		Map<String, Object> latest = json(call(get(ADMIN + "/" + id).cookie(y), 200));
		assertThat(latest).containsEntry("body", "X가 고친 내용").containsEntry("version", 1);

		call(delete(ADMIN + "/" + id + "?version=1").cookie(y), 204);
		assertThat(json(call(get(ADMIN + "/" + id).cookie(y), 404))).containsEntry("message", NOT_FOUND);
	}

	@Test
	@DisplayName("#1065-S5 일반 회원과 역할을 회수당한 관리자 쿠키는 관리자 목록·한 건 조회·쓰기·고치기·지우기에서 403이고, 로그인하지 않으면 회원 목록이 401이다")
	void onlyAdmins() throws Exception {
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		long id = id(write(admin, "점검 안내", "내용"));
		Cookie c = cookie(member("USER"), MemberRole.USER);
		long revoked = member("ADMIN");
		Cookie d = cookie(revoked, MemberRole.ADMIN);
		jdbc.update("update member set role = 'USER' where id = ?", revoked);

		for (Cookie cookie : new Cookie[] {c, d}) {
			List<MockHttpServletRequestBuilder> requests = List.of(get(ADMIN).cookie(cookie),
					get(ADMIN + "/" + id).cookie(cookie), json(post(ADMIN), cookie, body("새 공지", "내용")),
					json(put(ADMIN + "/" + id), cookie, edit("바꾼 제목", "바꾼 내용", 0)),
					delete(ADMIN + "/" + id + "?version=0").cookie(cookie));
			for (var request : requests) {
				Map<String, Object> denied = json(call(request, 403));
				if (cookie == d) assertThat(denied).containsEntry("message", DENIED).doesNotContainKey("version");
			}
		}
		assertThat(count()).isEqualTo(1);
		assertThat(json(call(get(ADMIN + "/" + id).cookie(admin), 200))).containsEntry("title", "점검 안내")
				.containsEntry("version", 0);

		call(get(MEMBER), 401);
		assertThat(JsonPath.<List<Object>>read(json(call(get(MEMBER).cookie(c), 200)), "$.items")).hasSize(1);
	}

	@Test
	@DisplayName("#1065-S6 회원 목록은 20건씩 커서로 이어 읽고, 그 사이 공지를 지우거나 새로 써도 빠지거나 겹치지 않는다. 잘못된 커서는 400이다")
	void memberListContinuesWithCursor() throws Exception {
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		Cookie user = cookie(member("USER"), MemberRole.USER);
		Map<String, Object> empty = json(call(get(MEMBER).cookie(user), 200));
		assertThat(JsonPath.<List<Object>>read(empty, "$.items")).isEmpty();
		assertThat(empty).containsEntry("nextCursor", null);

		for (int i = 1; i <= 21; i++) write(admin, "공지 " + i, "내용 " + i);
		// 같은 작성 시각이면 ID 내림차순이다. 마지막 두 공지를 같은 시각으로 두어 경계에서 비교가 이어지는지 본다
		jdbc.update("""
				update notice set created_at = (select created_at from notice where title = '공지 2')
				where title = '공지 1'
				""");

		Map<String, Object> first = json(call(get(MEMBER).cookie(user), 200));
		List<String> firstTitles = JsonPath.read(first, "$.items[*].title");
		assertThat(firstTitles).hasSize(20).first().isEqualTo("공지 21");
		assertThat(firstTitles.get(19)).isEqualTo("공지 2");
		String cursor = (String) first.get("nextCursor");
		assertThat(cursor).matches("[A-Za-z0-9_-]+");

		Map<String, Object> second = json(call(get(MEMBER + "?cursor=" + cursor).cookie(user), 200));
		assertThat(JsonPath.<List<String>>read(second, "$.items[*].title")).containsExactly("공지 1");
		assertThat(second).containsEntry("nextCursor", null);

		// 읽은 공지(커서 기준인 '공지 2' 포함)를 지우고 새 공지를 써도 "더 보기"는 '공지 1'만 한 번 보인다
		long basis = jdbc.queryForObject("select id from notice where title = '공지 2'", Long.class);
		long read = jdbc.queryForObject("select id from notice where title = '공지 10'", Long.class);
		call(delete(ADMIN + "/" + basis + "?version=0").cookie(admin), 204);
		call(delete(ADMIN + "/" + read + "?version=0").cookie(admin), 204);
		write(admin, "새 공지", "내용");
		assertThat(JsonPath.<List<String>>read(json(call(get(MEMBER + "?cursor=" + cursor).cookie(user), 200)),
				"$.items[*].title")).containsExactly("공지 1");
		assertThat(JsonPath.<List<String>>read(json(call(get(MEMBER).cookie(user), 200)), "$.items[*].title"))
				.first().isEqualTo("새 공지");

		// 작성 시각이 1970년 앞이거나 9999년 뒤인 커서는 PostgreSQL에 묻기 전에 막는다 (PR #1082 리뷰)
		String beforeEpoch = encode("-1:1");
		String tooLate = encode("9223372036854775807:1");
		for (String query : new String[] {"?cursor=", "?cursor=!!", "?cursor=YWJj", "?cursor=" + cursor + "&cursor="
				+ cursor, "?cursor=" + beforeEpoch, "?cursor=" + tooLate}) {
			assertThat(json(call(get(MEMBER + query).cookie(user), 400))).as("query=%s", query)
					.containsEntry("code", "VALIDATION").containsEntry("message", "cursor는 공지 목록이 준 값이어야 해요.");
		}
	}

	private Map<String, Object> write(Cookie admin, String title, String body) throws Exception {
		return json(call(json(post(ADMIN), admin, body(title, body)), 201));
	}

	private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Cookie cookie,
			String body) {
		return request.cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private static String body(String title, String body) {
		return "{\"title\":\"%s\",\"body\":\"%s\"}".formatted(escape(title), escape(body));
	}

	private static String edit(String title, String body, long version) {
		return "{\"title\":\"%s\",\"body\":\"%s\",\"version\":%d}".formatted(escape(title), escape(body), version);
	}

	// 테스트 문자열의 줄바꿈만 JSON 이스케이프로 바꾼다. \\u0000처럼 이미 이스케이프한 값은 그대로 둔다
	private static String escape(String value) {
		return value.replace("\n", "\\n");
	}

	private static String encode(String cursor) {
		return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(cursor.getBytes(UTF_8));
	}

	private static long id(Map<String, Object> notice) {
		return ((Number) notice.get("noticeId")).longValue();
	}

	private long count() {
		return jdbc.queryForObject("select count(*) from notice", Long.class);
	}

	private long member(String role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('notice-' || gen_random_uuid() || '@example.com',
				  '공지' || substr(md5(random()::text), 1, 6), '0001', ?, now())
				RETURNING id
				""", Long.class, role);
	}

	private Cookie cookie(long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

	private MockHttpServletResponse call(RequestBuilder request, int expectedStatus) throws Exception {
		MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
		assertThat(response.getStatus()).as("%s → %s", request, response.getContentAsString(UTF_8))
				.isEqualTo(expectedStatus);
		return response;
	}

	private static Map<String, Object> json(MockHttpServletResponse response) throws Exception {
		String content = response.getContentAsString(UTF_8);
		return content.isEmpty() ? Map.of() : JsonPath.read(content, "$");
	}
}
