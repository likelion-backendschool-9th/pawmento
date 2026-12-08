package com.pawmento.report.adapter.in.web;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.net.URI;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.global.security.JwtClaims;
import com.pawmento.report.application.port.in.DecideReportUseCase;
import com.pawmento.report.application.port.in.GetReportDetailUseCase;
import com.pawmento.report.application.port.in.ListReportsUseCase;

import jakarta.servlet.http.Cookie;

@WebMvcTest(controllers = AdminReportController.class,
		includeFilters = @ComponentScan.Filter(type = FilterType.REGEX,
				pattern = "com\\.pawmento\\.global\\.security\\.(SecurityConfig|SecurityErrorResponder)"))
class AdminReportControllerTest {
	private static final String REPORTS = "/api/v1/admin/reports";
	@Autowired MockMvc mvc;
	@MockitoBean ListReportsUseCase listReports;
	@MockitoBean GetReportDetailUseCase getReportDetail;
	@MockitoBean DecideReportUseCase decideReport;
	@MockitoBean JwtDecoder jwtDecoder;

	@ParameterizedTest
	@CsvSource(delimiter = '|', textBlock = """
			status=            | status는 PENDING, RESOLVED, DISMISSED 중 하나여야 해요.
			status=pending     | status는 PENDING, RESOLVED, DISMISSED 중 하나여야 해요.
			status=%C3%28     | status는 PENDING, RESOLVED, DISMISSED 중 하나여야 해요.
			size=              | size는 1 이상 50 이하의 정수여야 해요.
			size=0             | size는 1 이상 50 이하의 정수여야 해요.
			cursor=            | cursor는 양의 정수 신고 ID여야 해요.
			cursor=abc         | cursor는 양의 정수 신고 ID여야 해요.
			cursor=%2B1        | cursor는 양의 정수 신고 ID여야 해요.
			size=5&%73ize=6    | size는 1 이상 50 이하의 정수여야 해요.
			""")
	@DisplayName("#92-S5 비었거나 잘못된 목록 입력과 인코딩된 중복 키는 400 코드와 안내 문구를 반환한다")
	void mapsBadInputToValidationError(String query, String message) throws Exception {
		mvc.perform(get(URI.create(REPORTS + "?" + query)).with(actor("ADMIN")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"))
				.andExpect(jsonPath("$.message").value(message));

		verifyNoInteractions(listReports);
	}

	@Test
	@DisplayName("#92-S4 [권한] 실제 관리자 보안 필터에서 비로그인과 일반 회원은 유스케이스에 접근하지 못한다")
	void rejectsRequestsOutsideAdminRole() throws Exception {
		mvc.perform(get(REPORTS)).andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		mvc.perform(get(REPORTS).with(actor("USER"))).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		verifyNoInteractions(listReports);
	}

	@Test
	@DisplayName("#92-S4 [권한] 검증할 수 없는 액세스 토큰은 관리자 신고 목록에 접근하지 못한다")
	void rejectsInvalidAccessToken() throws Exception {
		when(jwtDecoder.decode("invalid-token")).thenThrow(new BadJwtException("invalid token"));

		mvc.perform(get(REPORTS).cookie(new Cookie(AccessTokenCookie.NAME, "invalid-token")))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
		verifyNoInteractions(listReports);
	}

	private RequestPostProcessor actor(String role) {
		String token = "test-token-" + role;
		when(jwtDecoder.decode(token)).thenReturn(Jwt.withTokenValue(token)
				.header("alg", "HS256").subject("8").claim(JwtClaims.ROLE, role).build());
		return request -> {
			request.setCookies(new Cookie(AccessTokenCookie.NAME, token));
			return request;
		};
	}

}
