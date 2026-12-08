package com.pawmento.inquiry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;

import jakarta.servlet.http.Cookie;

// 문의하기 일반 문의 백엔드 (docs/inquiry/inquiry.md #956-R1~R5, 작업 순서 1).
// 관리자 목록은 모든 테스트의 문의를 함께 읽으므로, 순서를 보는 문의는 보낸 시각을 아주 오래전으로 옮겨 맨 앞에 둔다
@PawmentoSpringTest
@AutoConfigureMockMvc
class InquiryScenarioTest {
	private static final String MINE = "/api/v1/inquiries/me";
	private static final String SUBMIT = "/api/v1/inquiries";
	private static final String ADMIN = "/api/v1/admin/inquiries";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired HardDeleteWithdrawnMembersUseCase hardDelete;

	@Test
	@DisplayName("#956-S1 문의를 보내면 201이고 내 문의 내역 맨 위에 답변 대기로 보이며, 틀린 입력은 400이고 문의가 생기지 않는다")
	void submitAndListMine() throws Exception {
		long a = member("USER");
		Cookie user = cookie(a, MemberRole.USER);
		submit(user, "BUG", "  예전 문의  ", "먼저 보낸 내용");

		Map<String, Object> created = json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON)
				.content(body("SERVICE", " \u3000앱 사용 문의\t", "\n산책 기록이 안 보여요 ")), 201));
		assertThat(created).containsOnlyKeys("inquiryId", "category", "title", "content", "status", "answer",
				"answeredAt", "createdAt");
		assertThat(created).containsEntry("category", "SERVICE").containsEntry("title", "앱 사용 문의")
				.containsEntry("content", "산책 기록이 안 보여요").containsEntry("status", "WAITING")
				.containsEntry("answer", null).containsEntry("answeredAt", null);

		Map<String, Object> mine = json(call(get(MINE).cookie(user), 200));
		assertThat(JsonPath.<Object>read(mine, "$.items[0].inquiryId")).isEqualTo(created.get("inquiryId"));
		assertThat(JsonPath.<List<String>>read(mine, "$.items[*].title")).containsExactly("앱 사용 문의", "예전 문의");
		assertThat(mine).containsEntry("page", 0).containsEntry("size", 20).containsEntry("totalElements", 2)
				.containsEntry("totalPages", 1);

		// 길이는 코드 포인트로 센다. 이모지 100개 제목과 2,000자 내용은 받는다
		submit(user, "ETC", "😀".repeat(100), "가".repeat(2000));
		long before = countOf(a);
		Map<String, String> invalid = Map.ofEntries(
				Map.entry(body("SERVICE", "   ", "내용"), "제목은 1~100자로 입력해 주세요."),
				Map.entry(body("SERVICE", "😀".repeat(101), "내용"), "제목은 1~100자로 입력해 주세요."),
				Map.entry(body("SERVICE", "제목", "가".repeat(2001)), "내용은 1~2,000자로 입력해 주세요."),
				Map.entry(body("SERVICE", "제목", " \n "), "내용은 1~2,000자로 입력해 주세요."),
				Map.entry("{\"title\":\"제목\",\"content\":\"내용\"}", "문의 유형을 선택해 주세요."),
				Map.entry(body("NOTICE", "제목", "내용"), "문의 유형을 선택해 주세요."),
				Map.entry(body("service", "제목", "내용"), "문의 유형을 선택해 주세요."),
				Map.entry(body("SERVICE", "제목\u0000", "내용"), "쓸 수 없는 문자가 있어요."),
				Map.entry(body("SERVICE", "제목", "내용\\ud800"), "쓸 수 없는 문자가 있어요."));
		for (var entry : invalid.entrySet()) {
			assertThat(json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON)
					.content(entry.getKey()), 400))).as("body=%s", entry.getKey())
					.containsEntry("code", "VALIDATION").containsEntry("message", entry.getValue());
		}
		for (String body : new String[] {
				"{\"category\":\"SERVICE\",\"title\":\"제목\",\"content\":\"내용\",\"eraseStoredLocations\":true}",
				"{\"category\":\"SERVICE\",\"title\":1,\"content\":\"내용\"}",
				"{\"category\":null,\"title\":\"제목\",\"content\":\"내용\"}", "[]", "{\"category\":"}) {
			assertThat(json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body),
					400))).as("body=%s", body).containsEntry("code", "VALIDATION");
		}
		call(post(SUBMIT).contentType(MediaType.APPLICATION_JSON).content(body("SERVICE", "제목", "내용")), 401);
		call(get(MINE), 401);
		assertThat(countOf(a)).isEqualTo(before);

		for (String query : new String[] {"?page=-1", "?page=a", "?page=", "?page=1&page=2", "?page=2147483648",
				"?page=107374183", "?page=2147483647"}) {
			assertThat(json(call(get(MINE + query).cookie(user), 400))).as("query=%s", query)
					.containsEntry("message", "page는 0 이상 107374182 이하의 정수여야 해요.");
		}
		assertThat(JsonPath.<List<Object>>read(json(call(get(MINE + "?page=1").cookie(user), 200)), "$.items"))
				.isEmpty();
		// 오프셋 107374182 × 20이 int에 들어가는 마지막 페이지는 빈 목록이다 (PR #976 리뷰)
		assertThat(JsonPath.<List<Object>>read(json(call(get(MINE + "?page=107374182").cookie(user), 200)),
				"$.items")).isEmpty();
	}

	@Test
	@DisplayName("#956-S8 위치 철회 접수 스위치가 꺼진 기본 설정에서는 위치 철회 문의가 400이고 문의가 생기지 않는다")
	void locationWithdrawalSwitchOff() throws Exception {
		long a = member("USER");
		Cookie user = cookie(a, MemberRole.USER);
		for (String body : new String[] {
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"위치정보 동의 철회 요청\",\"eraseStoredLocations\":true}",
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"위치정보 동의 철회 요청\",\"content\":\"내용\","
						+ "\"eraseStoredLocations\":false}",
				body("LOCATION_WITHDRAWAL", "제목", "내용")}) {
			assertThat(json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body),
					400))).as("body=%s", body).containsEntry("code", "VALIDATION")
					.containsEntry("message", "문의 유형을 선택해 주세요.");
		}
		assertThat(countOf(a)).isZero();
	}

	@Test
	@DisplayName("#956-S2 #956-S3 답변 대기는 먼저 온 순서로 보이고, 답변을 저장하면 답변 완료로 바뀌어 대기 목록에서 빠지며 회원이 내 문의 내역에서 답을 본다")
	void adminAnswersAndMemberSeesIt() throws Exception {
		long a = member("USER");
		Cookie user = cookie(a, MemberRole.USER);
		long adminId = member("ADMIN");
		Cookie admin = cookie(adminId, MemberRole.ADMIN);
		long first = submit(user, "SERVICE", "먼저 온 문의", "내용 1");
		long later = submit(user, "BUG", "나중 온 문의", "내용 2");
		long answered = submit(user, "ACCOUNT", "답변한 문의", "내용 3");
		moveCreatedAt(first, "2001-01-01T00:00:00Z");
		moveCreatedAt(later, "2001-01-02T00:00:00Z");
		moveCreatedAt(answered, "2001-01-03T00:00:00Z");
		answer(admin, answered, "먼저 답했어요", 0, 200);

		Map<String, Object> waiting = json(call(get(ADMIN + "?status=WAITING").cookie(admin), 200));
		List<Object> waitingIds = JsonPath.read(waiting, "$.items[*].inquiryId");
		assertThat(waitingIds.subList(0, 2)).containsExactly(id(first), id(later));
		assertThat(waitingIds).doesNotContain(id(answered));
		Map<String, Object> item = JsonPath.read(waiting, "$.items[0]");
		assertThat(item).containsOnlyKeys("inquiryId", "category", "title", "member", "createdAt", "status",
				"answeredAt");
		assertThat(item).containsEntry("category", "SERVICE").containsEntry("title", "먼저 온 문의")
				.containsEntry("createdAt", "2001-01-01T00:00:00Z").containsEntry("status", "WAITING")
				.containsEntry("answeredAt", null);
		assertThat(JsonPath.<Map<String, Object>>read(item, "$.member")).containsEntry("memberId", id(a))
				.containsEntry("nickname", nicknameOf(a)).containsEntry("tag", "0001").containsEntry("withdrawn", false);

		Map<String, Object> detail = json(call(get(ADMIN + "/" + first).cookie(admin), 200));
		assertThat(detail).containsOnlyKeys("inquiryId", "category", "title", "content", "member", "createdAt",
				"status", "answer", "answeredBy", "answeredAt", "version", "locationRevocation");
		assertThat(detail).containsEntry("content", "내용 1").containsEntry("version", 0)
				.containsEntry("locationRevocation", null);

		Map<String, Object> saved = answer(admin, first, "  확인해 보니 고쳐졌어요.  ", 0, 200);
		assertThat(saved).containsEntry("status", "ANSWERED").containsEntry("answer", "확인해 보니 고쳐졌어요.")
				.containsEntry("answeredBy", id(adminId)).containsEntry("version", 1);
		assertThat(saved.get("answeredAt")).isNotNull();
		assertThat(JsonPath.<List<Object>>read(json(call(get(ADMIN + "?status=WAITING").cookie(admin), 200)),
				"$.items[*].inquiryId")).doesNotContain(id(first)).startsWith(id(later));
		List<Object> answeredIds = JsonPath.read(json(call(get(ADMIN + "?status=ANSWERED").cookie(admin), 200)),
				"$.items[*].inquiryId");
		assertThat(answeredIds).contains(id(first), id(answered));
		// 답변 완료는 최신순이다
		assertThat(answeredIds.indexOf(id(answered))).isLessThan(answeredIds.indexOf(id(first)));
		assertThat(JsonPath.<List<Object>>read(json(call(get(ADMIN).cookie(admin), 200)), "$.items")).isNotEmpty();

		// 저장한 답변은 고칠 수 있고, 답변 시각과 답변한 관리자를 새로 쓴다
		long otherAdmin = member("ADMIN");
		Map<String, Object> edited = answer(cookie(otherAdmin, MemberRole.ADMIN), first, "오타를 고쳤어요.", 1, 200);
		assertThat(edited).containsEntry("answer", "오타를 고쳤어요.").containsEntry("answeredBy", id(otherAdmin))
				.containsEntry("status", "ANSWERED").containsEntry("version", 2);
		assertThat(Instant.parse((String) edited.get("answeredAt")))
				.isAfterOrEqualTo(Instant.parse((String) saved.get("answeredAt")));

		// #956-S3 회원은 답변과 답변 시각을 보고, 답변한 관리자와 version은 받지 않는다
		List<Map<String, Object>> items = JsonPath.read(json(call(get(MINE).cookie(user), 200)), "$.items");
		Map<String, Object> mine = items.stream().filter(i -> id(first).equals(i.get("inquiryId"))).findFirst()
				.orElseThrow();
		assertThat(mine).containsEntry("status", "ANSWERED").containsEntry("answer", "오타를 고쳤어요.")
				.containsEntry("answeredAt", edited.get("answeredAt")).doesNotContainKeys("answeredBy", "version");

		// 탈퇴 처리 중인 회원의 문의는 남고 닉네임 대신 탈퇴 표시다
		jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", a);
		assertThat(JsonPath.<Map<String, Object>>read(json(call(get(ADMIN + "/" + first).cookie(admin), 200)),
				"$.member")).containsEntry("memberId", id(a)).containsEntry("nickname", null)
				.containsEntry("tag", null).containsEntry("withdrawn", true);
	}

	@Test
	@DisplayName("#956-S2 관리자 목록·상세·답변의 틀린 조건과 본문은 400, 없는 문의는 404다")
	void adminInvalidInput() throws Exception {
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		long inquiry = submit(cookie(member("USER"), MemberRole.USER), "ETC", "제목", "내용");
		for (String query : new String[] {"?status=DONE", "?status=waiting", "?status=", "?page=-1", "?page=x",
				"?page=107374183", "?status=WAITING&page=2147483647"}) {
			assertThat(json(call(get(ADMIN + query).cookie(admin), 400))).as("query=%s", query)
					.containsEntry("code", "VALIDATION");
		}
		assertThat(json(call(get(ADMIN + "?page=107374183").cookie(admin), 400)))
				.containsEntry("message", "page는 0 이상 107374182 이하의 정수여야 해요.");
		for (String query : new String[] {"?page=107374182", "?status=WAITING&page=107374182"}) {
			assertThat(JsonPath.<List<Object>>read(json(call(get(ADMIN + query).cookie(admin), 200)), "$.items"))
					.as("query=%s", query).isEmpty();
		}
		for (String id : new String[] {"0", "-1", "abc", "01", "9223372036854775808"}) {
			assertThat(json(call(get(ADMIN + "/" + id).cookie(admin), 400))).as("id=%s", id)
					.containsEntry("message", "inquiryId는 양의 정수 문의 ID여야 해요.");
		}
		assertThat(json(call(get(ADMIN + "/9223372036854775807").cookie(admin), 404)))
				.containsEntry("code", "NOT_FOUND").containsEntry("message", "문의를 찾을 수 없어요.");
		call(put(ADMIN + "/9223372036854775807/answer").cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content("{\"answer\":\"답\",\"version\":0}"), 404);
		Map<String, String> invalid = Map.of(
				"{\"answer\":\"  \",\"version\":0}", "답변은 1~2,000자로 입력해 주세요.",
				"{\"answer\":\"" + "가".repeat(2001) + "\",\"version\":0}", "답변은 1~2,000자로 입력해 주세요.",
				"{\"version\":0}", "답변은 1~2,000자로 입력해 주세요.",
				"{\"answer\":\"답\"}", "version은 0 이상의 정수여야 해요.",
				"{\"answer\":\"답\",\"version\":-1}", "version은 0 이상의 정수여야 해요.");
		for (var entry : invalid.entrySet()) {
			assertThat(answer(admin, inquiry, entry.getKey(), 400)).as("body=%s", entry.getKey())
					.containsEntry("code", "VALIDATION").containsEntry("message", entry.getValue());
		}
		for (String body : new String[] {"{\"answer\":\"답\",\"version\":\"0\"}", "{\"answer\":\"답\",\"version\":0.5}",
				"{\"answer\":1,\"version\":0}", "{\"answer\":\"답\",\"version\":0,\"status\":\"WAITING\"}"}) {
			assertThat(answer(admin, inquiry, body, 400)).as("body=%s", body).containsEntry("code", "VALIDATION");
		}
		// 2,000자 답변은 받는다
		assertThat(answer(admin, inquiry, "가".repeat(2000), 0, 200)).containsEntry("version", 1);
	}

	@Test
	@DisplayName("#956-S4 내 문의 내역에 남의 문의는 없고, 일반 회원과 역할을 회수당한 관리자는 관리자 API에서 403이다")
	void accessIsLimited() throws Exception {
		Cookie a = cookie(member("USER"), MemberRole.USER);
		long b = member("USER");
		long ofA = submit(a, "SERVICE", "A의 문의", "A 내용");
		long ofB = submit(cookie(b, MemberRole.USER), "SERVICE", "B의 문의", "B 내용");
		assertThat(JsonPath.<List<Object>>read(json(call(get(MINE).cookie(cookie(b, MemberRole.USER)), 200)),
				"$.items[*].inquiryId")).containsExactly(id(ofB));

		Cookie c = cookie(member("USER"), MemberRole.USER);
		long d = member("ADMIN");
		Cookie revoked = cookie(d, MemberRole.ADMIN);
		call(get(ADMIN + "/" + ofA).cookie(revoked), 200);
		jdbc.update("UPDATE member SET role = 'USER' WHERE id = ?", d);
		for (Cookie cookie : new Cookie[] {c, revoked}) {
			call(get(ADMIN).cookie(cookie), 403);
			call(get(ADMIN + "/" + ofA).cookie(cookie), 403);
			call(put(ADMIN + "/" + ofA + "/answer").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
					.content("{\"answer\":\"답\",\"version\":0}"), 403);
		}
		assertThat(json(call(get(ADMIN).cookie(revoked), 403)))
				.containsEntry("message", "관리자만 문의를 조회하고 답할 수 있어요.");
		call(get(ADMIN), 401);
		assertThat(jdbc.queryForObject("SELECT status FROM inquiry WHERE id = ?", String.class, ofA))
				.isEqualTo("WAITING");
	}

	@Test
	@DisplayName("#956-S5 같은 version으로 읽은 두 관리자 중 늦은 답변 저장은 409이고 첫 답변이 남으며, 최신 version으로 다시 저장하면 성공한다")
	void answerConflict() throws Exception {
		long inquiry = submit(cookie(member("USER"), MemberRole.USER), "BUG", "충돌 문의", "내용");
		long x = member("ADMIN");
		long y = member("ADMIN");
		Cookie adminX = cookie(x, MemberRole.ADMIN);
		Cookie adminY = cookie(y, MemberRole.ADMIN);
		assertThat(json(call(get(ADMIN + "/" + inquiry).cookie(adminX), 200))).containsEntry("version", 0);
		assertThat(json(call(get(ADMIN + "/" + inquiry).cookie(adminY), 200))).containsEntry("version", 0);

		answer(adminX, inquiry, "X의 답변", 0, 200);
		assertThat(answer(adminY, inquiry, "Y의 답변", 0, 409)).containsEntry("code", "CONFLICT")
				.containsEntry("message", "다른 관리자가 먼저 바꿨어요. 최신 문의를 불러와 주세요.");
		Map<String, Object> row = jdbc.queryForMap(
				"SELECT answer, answered_by, version, status FROM inquiry WHERE id = ?", inquiry);
		assertThat(row).containsEntry("answer", "X의 답변").containsEntry("answered_by", x)
				.containsEntry("version", 1L).containsEntry("status", "ANSWERED");

		Map<String, Object> latest = json(call(get(ADMIN + "/" + inquiry).cookie(adminY), 200));
		assertThat(latest).containsEntry("version", 1).containsEntry("answer", "X의 답변");
		assertThat(answer(adminY, inquiry, "Y의 답변", 1, 200)).containsEntry("answer", "Y의 답변")
				.containsEntry("answeredBy", id(y)).containsEntry("version", 2);
	}

	@Test
	@DisplayName("#956-S7 하드 삭제된 회원의 문의는 답변한 것까지 모두 지워지고 다른 회원의 문의는 남는다")
	void hardDeleteRemovesInquiries() throws Exception {
		long a = member("USER");
		long b = member("USER");
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		submit(cookie(a, MemberRole.USER), "SERVICE", "A 문의 1", "내용");
		long answered = submit(cookie(a, MemberRole.USER), "BUG", "A 문의 2", "내용");
		long ofB = submit(cookie(b, MemberRole.USER), "ETC", "B 문의", "내용");
		answer(admin, answered, "답했어요", 0, 200);

		jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1"
				+ " WHERE id = ?", Timestamp.from(Instant.now().minus(Duration.ofDays(31))), a);
		hardDelete.deleteExpired();

		assertThat(countOf(a)).isZero();
		assertThat(jdbc.queryForList("SELECT id FROM inquiry WHERE member_id = ?", Long.class, b))
				.containsExactly(ofB);
		assertThat(jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE tablename = 'inquiry'"
				+ " AND indexname IN ('ix_inquiry_member_created', 'ix_inquiry_status_created')", String.class))
				.containsExactlyInAnyOrder("ix_inquiry_member_created", "ix_inquiry_status_created");
	}

	long submit(Cookie user, String category, String title, String content) throws Exception {
		Map<String, Object> created = json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON)
				.content(body(category, title, content)), 201));
		return ((Number) created.get("inquiryId")).longValue();
	}

	Map<String, Object> answer(Cookie admin, long inquiry, String answer, long version, int status) throws Exception {
		return answer(admin, inquiry, "{\"answer\":%s,\"version\":%d}".formatted(quote(answer), version), status);
	}

	Map<String, Object> answer(Cookie admin, long inquiry, String body, int status) throws Exception {
		return json(call(put(ADMIN + "/" + inquiry + "/answer").cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content(body), status));
	}

	// 반복문에서 쓴다. 실패 메시지에 요청을 남긴다
	MockHttpServletResponse call(RequestBuilder request, int expectedStatus) throws Exception {
		MockHttpServletResponse response = mvc.perform(request).andReturn().getResponse();
		assertThat(response.getStatus()).as("%s → %s", request, response.getContentAsString(UTF_8))
				.isEqualTo(expectedStatus);
		return response;
	}

	static Map<String, Object> json(MockHttpServletResponse response) throws Exception {
		String content = response.getContentAsString(UTF_8);
		return content.isEmpty() ? Map.of() : JsonPath.read(content, "$");
	}

	static String body(String category, String title, String content) {
		return "{\"category\":%s,\"title\":%s,\"content\":%s}".formatted(quote(category), quote(title), quote(content));
	}

	// 테스트 문자열에는 따옴표·역슬래시가 없다. \\ud800처럼 미리 쓴 이스케이프는 그대로 보낸다
	static String quote(String value) {
		return "\"" + value.replace("\n", "\\n").replace("\t", "\\t").replace("\u0000", "\\u0000") + "\"";
	}

	// JSON 숫자는 크기에 따라 Integer나 Long으로 읽히므로 응답 값과 같은 타입으로 맞춘다
	static Object id(long value) {
		return value <= Integer.MAX_VALUE ? (Object) (int) value : (Object) value;
	}

	void moveCreatedAt(long inquiry, String at) {
		jdbc.update("UPDATE inquiry SET created_at = ? WHERE id = ?", Timestamp.from(Instant.parse(at)), inquiry);
	}

	long countOf(long memberId) {
		return jdbc.queryForObject("SELECT count(*) FROM inquiry WHERE member_id = ?", Long.class, memberId);
	}

	String nicknameOf(long memberId) {
		return jdbc.queryForObject("SELECT nickname FROM member WHERE id = ?", String.class, memberId);
	}

	// 토큰 세대를 회원 행과 비교하므로(#155-S2) 실제 회원 행을 만들고 그 회원의 토큰을 쓴다
	Cookie cookie(long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

	long member(String role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('inquiry-' || gen_random_uuid() || '@example.com',
				  '문의' || substr(md5(random()::text), 1, 6), '0001', ?, now())
				RETURNING id
				""", Long.class, role);
	}
}
