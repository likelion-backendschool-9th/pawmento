package com.pawmento.inquiry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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
import com.pawmento.member.application.port.in.LoadLocationRevocationStatusesUseCase;
import com.pawmento.member.application.port.in.RevokeLocationConsentForInquiryUseCase;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;

import jakarta.servlet.http.Cookie;

// 관리자 문의 응답의 저장 위치 삭제 작업은 member의 지금 상태다 (docs/inquiry/location-revocation-status.md #1019-R1).
// 작업을 끝내는 처리기는 꺼져 있으므로(#775) 테스트가 작업 행을 COMPLETED로 바꾼다
@PawmentoSpringTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "pawmento.inquiry.location-withdrawal.enabled=true")
class InquiryRevocationStatusScenarioTest {
	private static final String SUBMIT = "/api/v1/inquiries";
	private static final String ADMIN = "/api/v1/admin/inquiries";

	@Autowired MockMvc mvc;
	@Autowired JdbcTemplate jdbc;
	@Autowired IssueTokenPort tokens;
	@MockitoSpyBean LoadLocationRevocationStatusesUseCase statuses;
	@MockitoSpyBean RevokeLocationConsentForInquiryUseCase revokeForInquiry;

	@Test
	@DisplayName("#1019-S1 #1019-S2 처리 당시 지우는 중이던 작업은 끝나기 전에는 PROCESSING이고, 끝난 뒤에는 답변 저장·상세 응답 모두 COMPLETED이며, 목록은 member를 부르지 않고 문의에 저장한 처리 당시 값은 그대로다")
	void completedJobShowsCompleted() throws Exception {
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		long inquiry = submitWithdrawal(consentedMember(), true);
		Map<String, Object> processed = process(admin, inquiry);
		assertThat(processed).containsEntry("revocationStatus", "PROCESSING");
		long revocationId = ((Number) processed.get("revocationId")).longValue();

		// S2: 처리기가 아직 돌지 않았다
		assertThat(revocationOf(detail(admin, inquiry))).containsEntry("revocationId", id(revocationId))
				.containsEntry("revocationStatus", "PROCESSING");

		// S1: 처리기가 작업을 끝냈다
		complete(revocationId);
		Map<String, Object> answered = json(call(put(ADMIN + "/" + inquiry + "/answer").cookie(admin)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"answer\":\"처리했어요\",\"version\":%d}".formatted(
						((Number) processed.get("version")).longValue())), 200));
		assertThat(revocationOf(answered)).containsEntry("revocationId", id(revocationId))
				.containsEntry("revocationStatus", "COMPLETED");
		assertThat(revocationOf(detail(admin, inquiry))).containsEntry("revocationStatus", "COMPLETED");
		// 목록 항목에는 작업 상태가 없으므로 member를 부르지 않는다
		clearInvocations(statuses);
		List<Object> listed = JsonPath.read(
				call(get(ADMIN + "?status=ANSWERED").cookie(admin), 200).getContentAsString(UTF_8),
				"$.items[*].inquiryId");
		assertThat(listed).contains(id(inquiry));
		verify(statuses, never()).statuses(any());

		assertThat(jdbc.queryForObject("SELECT revocation_status FROM inquiry WHERE id = ?", String.class, inquiry))
				.as("처리 당시 값은 고치지 않는다").isEqualTo("PROCESSING");
	}

	@Test
	@DisplayName("#1019-S6 첫 처리 응답을 잃고 다시 처리하면 member 철회를 다시 부르지 않고 처음 저장한 PROCESSING을 돌려주며, 이어서 읽은 상세는 COMPLETED다")
	void retryReturnsStoredValueAndDetailIsCurrent() throws Exception {
		Cookie admin = cookie(member("ADMIN"), MemberRole.ADMIN);
		long memberId = consentedMember();
		long inquiry = submitWithdrawal(memberId, true);
		Map<String, Object> first = process(admin, inquiry);
		long revocationId = ((Number) first.get("revocationId")).longValue();
		complete(revocationId);
		clearInvocations(revokeForInquiry);

		Map<String, Object> retried = process(admin, inquiry);
		assertThat(retried).isEqualTo(first);
		assertThat(retried).containsEntry("outcome", "ACCEPTED").containsEntry("revocationStatus", "PROCESSING");
		verify(revokeForInquiry, never()).revoke(any());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM location_revocation WHERE member_id = ?", Long.class,
				memberId)).isEqualTo(1);
		assertThat(revocationOf(detail(admin, inquiry))).containsEntry("revocationStatus", "COMPLETED");
	}

	@Test
	@DisplayName("#1019-S3 작업 ID가 없는 위치 철회 문의는 작업 ID·상태가 null이고 일반 문의는 locationRevocation이 null이며, 작업 ID가 없는 상세는 member를 부르지 않는다")
	void noJobIdSkipsMember() throws Exception {
		long adminId = member("ADMIN");
		Cookie admin = cookie(adminId, MemberRole.ADMIN);
		long waiting = submitWithdrawal(consentedMember(), true);
		long consentOnly = submitWithdrawal(consentedMember(), false);
		process(admin, consentOnly);
		long gone = consentedMember();
		long closed = submitWithdrawal(gone, true);
		jdbc.update("UPDATE member SET status = 'WITHDRAWN', withdrawn_at = now() WHERE id = ?", gone);
		assertThat(process(admin, closed)).containsEntry("outcome", "MEMBER_NOT_FOUND");
		long general = submit(cookie(consentedMember(), MemberRole.USER),
				"{\"category\":\"SERVICE\",\"title\":\"제목\",\"content\":\"내용\"}");

		clearInvocations(statuses);
		for (long inquiry : new long[] {waiting, consentOnly, closed}) {
			assertThat(revocationOf(detail(admin, inquiry))).as("inquiry=%d", inquiry)
					.containsEntry("revocationId", null).containsEntry("revocationStatus", null);
		}
		assertThat(detail(admin, general)).containsEntry("locationRevocation", null);
		verify(statuses, never()).statuses(any());
	}

	Map<String, Object> process(Cookie admin, long inquiry) throws Exception {
		return json(call(post(ADMIN + "/" + inquiry + "/location-revocation").cookie(admin), 200));
	}

	Map<String, Object> detail(Cookie admin, long inquiry) throws Exception {
		return json(call(get(ADMIN + "/" + inquiry).cookie(admin), 200));
	}

	@SuppressWarnings("unchecked")
	static Map<String, Object> revocationOf(Map<String, Object> inquiry) {
		return (Map<String, Object>) inquiry.get("locationRevocation");
	}

	void complete(long revocationId) {
		jdbc.update("UPDATE location_revocation SET status = 'COMPLETED', completed_at = now() WHERE id = ?",
				revocationId);
	}

	long submitWithdrawal(long memberId, boolean erase) throws Exception {
		return submit(cookie(memberId, MemberRole.USER),
				"{\"category\":\"LOCATION_WITHDRAWAL\",\"title\":\"위치정보 동의 철회 요청\",\"eraseStoredLocations\":%s}"
						.formatted(erase));
	}

	long submit(Cookie user, String body) throws Exception {
		Map<String, Object> created = json(
				call(post(SUBMIT).cookie(user).contentType(MediaType.APPLICATION_JSON).content(body), 201));
		return ((Number) created.get("inquiryId")).longValue();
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
				  '상태' || substr(md5(random()::text), 1, 6), '0001', ?, now())
				RETURNING id
				""", Long.class, role);
	}

	long consentedMember() {
		long id = member("USER");
		jdbc.update("UPDATE member SET location_consent_version = 1, location_consent_revision = 1 WHERE id = ?", id);
		return id;
	}
}
