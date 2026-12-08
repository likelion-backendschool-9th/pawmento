package com.pawmento.inquiry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.inquiry.application.port.out.InquiryRevocationPort;
import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;

import jakarta.servlet.http.Cookie;

// 문의하기 위치 철회 접수와 처리 (docs/inquiry/inquiry.md #956-R6, 작업 순서 4). 접수 스위치를 켠 설정으로 돌린다.
// 꺼진 설정의 400은 InquiryScenarioTest가 기본 설정으로 확인한다.
// 결과 저장(3단계) 실패는 InquiryRevocationPort.record를 한 번 실패시켜 만든다
@PawmentoSpringTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "pawmento.inquiry.location-withdrawal.enabled=true")
@ExtendWith(OutputCaptureExtension.class)
class InquiryLocationRevocationScenarioTest {
	private static final String SUBMIT = "/api/v1/inquiries";
	private static final String MINE = "/api/v1/inquiries/me";
	private static final String ADMIN = "/api/v1/admin/inquiries";
	private static final String TITLE = "위치정보 동의 철회 요청";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@Autowired RevokeLocationConsentUseCase revokeLocationConsent;
	@Autowired HardDeleteWithdrawnMembersUseCase hardDelete;
	@MockitoSpyBean InquiryRevocationPort revocationPort;

	@Test
	@DisplayName("#956-S8 위치 철회 문의는 내용 없이 보낼 수 있고 삭제 요청 여부와 접수 때 동의 세대가 저장되며, 삭제 여부가 빠지거나 다른 유형에 오면 400이다")
	void submitLocationWithdrawal() throws Exception {
		long a = consentedMember();
		Cookie user = cookie(a, MemberRole.USER);

		Map<String, Object> created = json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON)
				.content(withdrawal(true, null)), 201));
		assertThat(created).containsEntry("category", "LOCATION_WITHDRAWAL").containsEntry("title", TITLE)
				.containsEntry("content", "").containsEntry("status", "WAITING");
		long inquiry = ((Number) created.get("inquiryId")).longValue();
		assertThat(jdbc.queryForMap("SELECT erase_stored_locations, consent_revision, revocation_request_id"
				+ " FROM inquiry WHERE id = ?", inquiry)).containsEntry("erase_stored_locations", true)
				.containsEntry("consent_revision", 1L).containsEntry("revocation_request_id", null);
		assertThat(JsonPath.<Object>read(json(call(get(MINE).cookie(user), 200)), "$.items[0].inquiryId"))
				.isEqualTo(id(inquiry));
		// 빈 내용과 공백만 있는 내용도 받는다
		call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON).content(withdrawal(false, "  ")), 201);

		long before = countOf(a);
		Map<String, String> invalid = Map.of(
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"" + TITLE + "\"}", "저장된 위치도 지울지 골라 주세요.",
				"{\"category\":\"SERVICE\",\"title\":\"제목\",\"content\":\"내용\",\"eraseStoredLocations\":false}",
				"저장된 위치 삭제는 위치정보 동의 철회 문의에서만 고를 수 있어요.",
				withdrawal(true, "가".repeat(2001)), "내용은 2,000자까지 입력해 주세요.",
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\" \",\"eraseStoredLocations\":true}",
				"제목은 1~100자로 입력해 주세요.");
		for (var entry : invalid.entrySet()) {
			assertThat(json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON)
					.content(entry.getKey()), 400))).as("body=%s", entry.getKey())
					.containsEntry("code", "VALIDATION").containsEntry("message", entry.getValue());
		}
		for (String body : new String[] {
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"제목\",\"eraseStoredLocations\":null}",
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"제목\",\"eraseStoredLocations\":\"true\"}",
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"제목\",\"eraseStoredLocations\":1}"}) {
			assertThat(json(call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body),
					400))).as("body=%s", body).containsEntry("code", "VALIDATION");
		}
		assertThat(countOf(a)).isEqualTo(before);
	}

	@Test
	@DisplayName("#956-S9 처리 전 답변은 409이고, 동의만 철회·전체 철회·기존 작업 연결을 처리하며, 결과 저장이 실패한 뒤 다시 눌러도 작업은 하나이고 최초 처리자와 시각이 남는다. 결과 저장 실패 뒤 회원이 탈퇴해도 원래 결과다. 응답과 로그에 이메일이 없고, 요청 ID별 기록은 하드 삭제 때 지워진다")
	void adminProcessesRevocation(CapturedOutput output) throws Exception {
		long a = consentedMember();
		long b = consentedMember();
		long d = consentedMember();
		long inquiryA = submitWithdrawal(a, false);
		long inquiryB = submitWithdrawal(b, true);
		long inquiryD = submitWithdrawal(d, true);
		// D는 문의를 보낸 뒤 같은 동의 세대로 앱에서 전체 철회를 했다
		RevokeAllLocationConsentResult appRevocation = revokeLocationConsent
				.revokeAll(new RevokeAllLocationConsentCommand(d, UUID.randomUUID(), 1));
		long x = member("ADMIN");
		long y = member("ADMIN");
		Cookie adminX = cookie(x, MemberRole.ADMIN);
		Cookie adminY = cookie(y, MemberRole.ADMIN);

		Map<String, Object> detailA = json(call(get(ADMIN + "/" + inquiryA).cookie(adminX), 200));
		assertThat(JsonPath.<Map<String, Object>>read(detailA, "$.locationRevocation"))
				.containsEntry("eraseStoredLocations", false).containsEntry("outcome", null)
				.containsEntry("processedAt", null).containsEntry("revocationId", null);
		// 처리 전 답변 저장은 409이고 답변 대기로 남는다
		assertThat(answer(adminX, inquiryA, 0, 409)).containsEntry("code", "INQUIRY_REVOCATION_REQUIRED")
				.containsEntry("message", "위치정보 동의 철회를 먼저 처리한 뒤 답해 주세요.");
		assertThat(statusOf(inquiryA)).isEqualTo("WAITING");

		// A: 동의만 철회하고 작업은 없다
		Map<String, Object> resultA = process(adminX, inquiryA, 200);
		assertThat(resultA).containsOnlyKeys("inquiryId", "outcome", "processedAt", "processedBy", "revocationId",
				"revocationStatus", "status", "version");
		assertThat(resultA).containsEntry("outcome", "ACCEPTED").containsEntry("processedBy", id(x))
				.containsEntry("revocationId", null).containsEntry("revocationStatus", null)
				.containsEntry("status", "WAITING").containsEntry("version", 1);
		assertThat(resultA.get("processedAt")).isNotNull();
		assertThat(locationConsentVersionOf(a)).isNull();
		assertThat(revocationsOf(a)).isZero();

		// B: 첫 시도에서 철회는 됐지만 결과 저장이 실패한다. Y가 다시 누르면 같은 요청 ID로 같은 작업에 연결된다
		doThrow(new IllegalStateException("결과 저장 실패")).doCallRealMethod().when(revocationPort)
				.record(eq(inquiryB), any(), any());
		failsToRecord(adminX, inquiryB);
		assertThat(revocationsOf(b)).isEqualTo(1);
		assertThat(jdbc.queryForObject("SELECT revocation_outcome FROM inquiry WHERE id = ?", String.class,
				inquiryB)).isNull();
		Map<String, Object> resultB = process(adminY, inquiryB, 200);
		assertThat(resultB).containsEntry("outcome", "ACCEPTED").containsEntry("processedBy", id(x))
				.containsEntry("revocationStatus", "PROCESSING");
		assertThat(revocationsOf(b)).isEqualTo(1);
		assertThat(((Number) resultB.get("revocationId")).longValue()).isEqualTo(revocationIdOf(b));
		// 처리 시각은 Y가 누른 때가 아니라 X의 첫 처리 때 member가 남긴 값이다
		assertThat(Instant.parse((String) resultB.get("processedAt"))).isEqualTo(jdbc.queryForObject(
				"SELECT processed_at FROM location_revocation_request WHERE member_id = ?", Timestamp.class, b)
				.toInstant());
		assertThat(locationConsentVersionOf(b)).isNull();
		// 다시 눌러도 저장된 결과를 그대로 돌려준다
		assertThat(process(adminY, inquiryB, 200)).isEqualTo(resultB);

		// D: 앱 철회가 만든 작업에 연결되고 새 작업이 생기지 않는다. 결과 저장을 한 번 실패시키고,
		// 그 작업이 끝난 뒤 D가 다시 동의한 다음 다시 눌러도 STALE이 아니라 같은 작업의 ACCEPTED다
		doThrow(new IllegalStateException("결과 저장 실패")).doCallRealMethod().when(revocationPort)
				.record(eq(inquiryD), any(), any());
		failsToRecord(adminX, inquiryD);
		assertThat(revocationsOf(d)).isEqualTo(1);
		jdbc.update("UPDATE location_revocation SET status = 'COMPLETED', completed_at = now() WHERE id = ?",
				appRevocation.revocationId());
		call(post("/api/v1/members/me/consents/location").cookie(cookie(d, MemberRole.USER))
				.contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"), 204);
		assertThat(revisionOf(d)).isEqualTo(2);
		Map<String, Object> resultD = process(adminY, inquiryD, 200);
		assertThat(resultD).containsEntry("outcome", "ACCEPTED").containsEntry("processedBy", id(x))
				.containsEntry("revocationId", id(appRevocation.revocationId()))
				.containsEntry("revocationStatus", "COMPLETED");
		assertThat(revocationsOf(d)).isEqualTo(1);
		assertThat(locationConsentVersionOf(d)).as("재동의는 지우지 않는다").isEqualTo(1);

		// 철회와 요청 ID 기록이 커밋된 뒤 결과 저장만 실패하고 회원이 탈퇴해도, 다시 누르면 원래 결과다 (#996 리뷰)
		for (boolean erase : new boolean[] {false, true}) {
			long g = consentedMember();
			long inquiryG = submitWithdrawal(g, erase);
			doThrow(new IllegalStateException("결과 저장 실패")).doCallRealMethod().when(revocationPort)
					.record(eq(inquiryG), any(), any());
			failsToRecord(adminX, inquiryG);
			jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", g);
			Map<String, Object> resultG = process(adminY, inquiryG, 200);
			assertThat(resultG).as("erase=%s", erase).containsEntry("outcome", "ACCEPTED")
					.containsEntry("processedBy", id(x)).containsEntry("status", "WAITING");
			assertThat(resultG.get("revocationId") != null).as("erase=%s", erase).isEqualTo(erase);
			assertThat(revocationsOf(g)).isEqualTo(erase ? 1 : 0);
		}

		// 결과가 있으면 답할 수 있다
		Map<String, Object> answered = answer(adminX, inquiryA, ((Number) resultA.get("version")).longValue(), 200);
		assertThat(answered).containsEntry("status", "ANSWERED");
		assertThat(JsonPath.<Map<String, Object>>read(answered, "$.locationRevocation"))
				.containsEntry("outcome", "ACCEPTED").containsEntry("processedBy", id(x));

		for (long member : new long[] {a, b, d}) {
			String email = emailOf(member);
			assertThat(output.getAll()).as("로그에 이메일이 없다").doesNotContain(email);
			for (long inquiry : new long[] {inquiryA, inquiryB, inquiryD}) {
				assertThat(call(get(ADMIN + "/" + inquiry).cookie(adminX), 200).getContentAsString(UTF_8))
						.doesNotContain(email);
			}
		}

		// 요청 ID별 기록은 회원이 하드 삭제될 때 문의·철회 작업과 함께 지워진다
		assertThat(requestRecordsOf(a) + requestRecordsOf(b)).isEqualTo(2);
		jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = ?, auth_version = auth_version + 1"
				+ " WHERE id IN (?, ?)", Timestamp.from(Instant.now().minus(Duration.ofDays(31))), a, b);
		hardDelete.deleteExpired();
		assertThat(requestRecordsOf(a) + requestRecordsOf(b) + revocationsOf(b) + countOf(a) + countOf(b)).isZero();
	}

	@Test
	@DisplayName("#956-S10 접수 뒤 재동의면 보류이고 다시 눌러도 같은 보류이며, 위치 철회가 아닌 문의는 400, 탈퇴한 회원은 종료되어 답변이 409이고 복구하면 종료로 보이며, 탈퇴 판정 뒤 결과 저장 전에 복구해도 철회되지 않고 종료이며, 일반 회원은 403이다")
	void holdAndReject() throws Exception {
		long c = consentedMember();
		Cookie userC = cookie(c, MemberRole.USER);
		long inquiryC = submitWithdrawal(c, true);
		// C가 처리 전에 다시 동의하고 새 위치를 남겼다
		call(post("/api/v1/members/me/consents/location").cookie(userC).contentType(MediaType.APPLICATION_JSON)
				.content("{\"version\":1}"), 204);
		jdbc.update("""
				INSERT INTO location_usage_records (member_id, purpose, source, recipient, used_at, used_on)
				VALUES (?, 'WALK_RECORD', 'DEVICE', 'OPERATOR', now(), current_date)
				""", c);
		long adminId = member("ADMIN");
		Cookie admin = cookie(adminId, MemberRole.ADMIN);

		Map<String, Object> held = process(admin, inquiryC, 200);
		assertThat(held).containsEntry("outcome", "ON_HOLD").containsEntry("processedBy", id(adminId))
				.containsEntry("revocationId", null).containsEntry("status", "WAITING");
		assertThat(locationConsentVersionOf(c)).isEqualTo(1);
		assertThat(revocationsOf(c)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM location_usage_records WHERE member_id = ?", Long.class,
				c)).isEqualTo(1);
		String requestId = jdbc.queryForObject("SELECT revocation_request_id::text FROM inquiry WHERE id = ?",
				String.class, inquiryC);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM location_revocation_request WHERE request_id = ?::uuid",
				Long.class, requestId)).as("보류는 member에 기록을 남기지 않는다").isZero();
		// 다시 눌러도 member를 부르지 않고 같은 보류다. 보류된 문의에는 답할 수 있다
		assertThat(process(admin, inquiryC, 200)).isEqualTo(held);
		answer(admin, inquiryC, ((Number) held.get("version")).longValue(), 200);

		long other = submit(userC, "{\"category\":\"SERVICE\",\"title\":\"제목\",\"content\":\"내용\"}");
		assertThat(process(admin, other, 400)).containsEntry("code", "VALIDATION")
				.containsEntry("message", "위치정보 동의 철회 문의만 철회를 처리할 수 있어요.");
		process(admin, Long.MAX_VALUE, 404);
		assertThat(json(call(post(ADMIN + "/0/location-revocation").cookie(admin), 400)))
				.containsEntry("message", "inquiryId는 양의 정수 문의 ID여야 해요.");

		// 그 사이 탈퇴한 회원의 문의는 종료된다
		long e = consentedMember();
		long inquiryE = submitWithdrawal(e, true);
		jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", e);
		Map<String, Object> closed = process(admin, inquiryE, 200);
		assertThat(closed).containsEntry("outcome", "MEMBER_NOT_FOUND").containsEntry("status", "CLOSED")
				.containsEntry("processedBy", id(adminId));
		assertThat(locationConsentVersionOf(e)).as("탈퇴한 회원은 바꾸지 않는다").isEqualTo(1);
		assertThat(JsonPath.<List<Object>>read(json(call(get(ADMIN + "?status=WAITING").cookie(admin), 200)),
				"$.items[*].inquiryId")).doesNotContain(id(inquiryE));
		assertThat(JsonPath.<List<Object>>read(json(call(get(ADMIN + "?status=CLOSED").cookie(admin), 200)),
				"$.items[*].inquiryId")).contains(id(inquiryE));
		assertThat(answer(admin, inquiryE, ((Number) closed.get("version")).longValue(), 409))
				.containsEntry("code", "INQUIRY_CLOSED").containsEntry("message", "회원이 탈퇴해 답변 없이 종료된 문의예요.");
		// 보관 기간 안에 복구하면 내 문의 내역에서 종료로 보인다
		jdbc.update("UPDATE member SET status = 'ACTIVE', withdrawn_at = NULL WHERE id = ?", e);
		assertThat(JsonPath.<Map<String, Object>>read(json(call(get(MINE).cookie(cookie(e, MemberRole.USER)), 200)),
				"$.items[0]")).containsEntry("inquiryId", id(inquiryE)).containsEntry("status", "CLOSED");

		// 탈퇴 판정 뒤 결과 저장 전에 회원이 복구해도, 같은 요청 ID는 철회를 실행하지 않고 처음 판정대로 종료된다 (#996 리뷰)
		long h = consentedMember();
		long inquiryH = submitWithdrawal(h, true);
		jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", h);
		doThrow(new IllegalStateException("결과 저장 실패")).doCallRealMethod().when(revocationPort)
				.record(eq(inquiryH), any(), any());
		failsToRecord(admin, inquiryH);
		assertThat(jdbc.queryForObject("SELECT outcome FROM location_revocation_request WHERE member_id = ?",
				String.class, h)).isEqualTo("MEMBER_NOT_FOUND");
		jdbc.update("UPDATE member SET status = 'ACTIVE', withdrawn_at = NULL WHERE id = ?", h);
		long otherAdmin = member("ADMIN");
		Map<String, Object> closedH = process(cookie(otherAdmin, MemberRole.ADMIN), inquiryH, 200);
		assertThat(closedH).containsEntry("outcome", "MEMBER_NOT_FOUND").containsEntry("status", "CLOSED")
				.containsEntry("processedBy", id(adminId)).containsEntry("revocationId", null);
		assertThat(Instant.parse((String) closedH.get("processedAt"))).isEqualTo(jdbc.queryForObject(
				"SELECT processed_at FROM location_revocation_request WHERE member_id = ?", Timestamp.class, h)
				.toInstant());
		assertThat(locationConsentVersionOf(h)).as("복구한 회원의 동의는 그대로다").isEqualTo(1);
		assertThat(revocationsOf(h)).isZero();

		// 일반 회원은 403이고 문의는 그대로다
		long f = consentedMember();
		long inquiryF = submitWithdrawal(f, false);
		assertThat(process(cookie(f, MemberRole.USER), inquiryF, 403)).containsEntry("code", "FORBIDDEN");
		assertThat(jdbc.queryForObject("SELECT revocation_request_id FROM inquiry WHERE id = ?", UUID.class,
				inquiryF)).isNull();
		assertThat(locationConsentVersionOf(f)).isEqualTo(1);
		call(post(ADMIN + "/" + inquiryF + "/location-revocation"), 401);
	}

	// 결과 저장 실패는 전역 처리기가 다루지 않는 예외라 MockMvc 밖으로 던져진다
	void failsToRecord(Cookie admin, long inquiry) {
		assertThatThrownBy(() -> mvc.perform(post(ADMIN + "/" + inquiry + "/location-revocation").cookie(admin)))
				.hasRootCauseMessage("결과 저장 실패");
	}

	Map<String, Object> process(Cookie admin, long inquiry, int status) throws Exception {
		return json(call(post(ADMIN + "/" + inquiry + "/location-revocation").cookie(admin), status));
	}

	Map<String, Object> answer(Cookie admin, long inquiry, long version, int status) throws Exception {
		return json(call(put(ADMIN + "/" + inquiry + "/answer").cookie(admin).contentType(MediaType.APPLICATION_JSON)
				.content("{\"answer\":\"처리했어요\",\"version\":%d}".formatted(version)), status));
	}

	long submitWithdrawal(long memberId, boolean erase) throws Exception {
		return submit(cookie(memberId, MemberRole.USER), withdrawal(erase, null));
	}

	long submit(Cookie user, String body) throws Exception {
		Map<String, Object> created = json(
				call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body), 201));
		return ((Number) created.get("inquiryId")).longValue();
	}

	static String withdrawal(boolean erase, String content) {
		String contentKey = content == null ? "" : ",\"content\":\"" + content + "\"";
		return "{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"%s\"%s,\"eraseStoredLocations\":%s}"
				.formatted(TITLE, contentKey, erase);
	}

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

	static Object id(long value) {
		return value <= Integer.MAX_VALUE ? (Object) (int) value : (Object) value;
	}

	Cookie cookie(long memberId, MemberRole role) {
		return new Cookie(AccessTokenCookie.NAME, tokens.issue(memberId, role, 1));
	}

	long member(String role) {
		return jdbc.queryForObject("""
				INSERT INTO member (email, nickname, tag, role, created_at)
				VALUES ('inquiry-' || gen_random_uuid() || '@example.com',
				  '철회' || substr(md5(random()::text), 1, 6), '0001', ?, now())
				RETURNING id
				""", Long.class, role);
	}

	// 위치정보 이용약관 1판에 동의해 세대가 1인 회원
	long consentedMember() {
		long id = member("USER");
		jdbc.update("UPDATE member SET location_consent_version = 1, location_consent_revision = 1 WHERE id = ?", id);
		return id;
	}

	String statusOf(long inquiry) {
		return jdbc.queryForObject("SELECT status FROM inquiry WHERE id = ?", String.class, inquiry);
	}

	long countOf(long memberId) {
		return jdbc.queryForObject("SELECT count(*) FROM inquiry WHERE member_id = ?", Long.class, memberId);
	}

	Integer locationConsentVersionOf(long memberId) {
		return jdbc.queryForObject("SELECT location_consent_version FROM member WHERE id = ?", Integer.class,
				memberId);
	}

	long revisionOf(long memberId) {
		return jdbc.queryForObject("SELECT location_consent_revision FROM member WHERE id = ?", Long.class, memberId);
	}

	long revocationsOf(long memberId) {
		return jdbc.queryForObject("SELECT count(*) FROM location_revocation WHERE member_id = ?", Long.class,
				memberId);
	}

	long requestRecordsOf(long memberId) {
		return jdbc.queryForObject("SELECT count(*) FROM location_revocation_request WHERE member_id = ?", Long.class,
				memberId);
	}

	long revocationIdOf(long memberId) {
		return jdbc.queryForObject("SELECT id FROM location_revocation WHERE member_id = ?", Long.class, memberId);
	}

	String emailOf(long memberId) {
		return jdbc.queryForObject("SELECT email FROM member WHERE id = ?", String.class, memberId);
	}
}
