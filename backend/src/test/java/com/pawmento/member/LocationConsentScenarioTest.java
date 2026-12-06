package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import com.pawmento.member.application.exception.LocationConsentRequiredException;
import com.pawmento.member.application.port.in.CheckLocationConsentUseCase;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/signup-consent.md의 위치정보 동의(#506-S13·S14·S16의 동의 부분)에 있다.
// 위치 기능(산책·다이어리 위치·사진 위치)에서 막는 것(S15)과 철회 때 저장된 위치를 지우는 것(S16의 파기, Q3)은 작업 순서 8단계다.
// 다른 도메인은 CheckLocationConsentUseCase로 묻는다. 여기서는 입력 포트를 직접 불러 확인한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class LocationConsentScenarioTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private CheckLocationConsentUseCase checkLocationConsent;

	@Autowired
	private GetLocationConsentUseCase getLocationConsent;

	@Test
	@DisplayName("#506-S13 위치정보에 동의하지 않고 가입했거나 옛 버전에 동의한 회원은 locationConsentRequired가 true이고 위치 기능 확인에서 LocationConsentRequiredException으로 막힌다. 지금 버전에 동의한 회원은 false이고 통과한다. 동의 조회(#678)는 예외 없이 같은 판단과 지금 약관 버전을 돌려준다. 403 응답은 위치 기능 API를 막는 8단계(#506-S15)에서 확인한다")
	void locationConsentRequired() throws Exception {
		String without = signUp(false);
		String with = signUp(true);

		me(without).andExpect(status().isOk()).andExpect(jsonPath("$.locationConsentRequired").value(true));
		me(with).andExpect(status().isOk()).andExpect(jsonPath("$.locationConsentRequired").value(false));
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(idOf(without)))
			.isInstanceOf(LocationConsentRequiredException.class);
		assertThatCode(() -> checkLocationConsent.requireConsent(idOf(with))).doesNotThrowAnyException();
		// 업로드 세션처럼 값으로 고르는 곳은 막지 않고 같은 판단을 받는다 (#678)
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(without))).consented()).isFalse();
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(with))).consented()).isTrue();
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(with))).currentVersion()).isEqualTo(1);

		// 위치정보 이용약관이 개정돼 옛 버전에 동의한 회원은 다시 동의해야 한다
		jdbcTemplate.update("update member set location_consent_version = 0 where email = ?", with);
		me(with).andExpect(jsonPath("$.locationConsentRequired").value(true));
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(idOf(with)))
			.isInstanceOf(LocationConsentRequiredException.class);
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(with))).consented()).as("옛 버전 동의").isFalse();
	}

	@Test
	@DisplayName("#506-S14 나중에 지금 버전으로 동의하면 204이고 위치 동의 버전과 LOCATION 이력이 남아 위치 기능 확인을 통과한다. 옛 버전은 409 CONSENT_OUTDATED, 버전이 없으면 400이며 둘 다 저장되지 않는다")
	void agreeLater() throws Exception {
		String email = signUp(false);
		Cookie cookie = cookie(email);

		agree(cookie, "{\"version\":0}").andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONSENT_OUTDATED"));
		agree(cookie, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
		assertThat(locationConsentVersionOf(email)).as("거절된 요청 뒤 위치 동의 버전").isNull();
		assertThat(locationRows(email)).as("거절된 요청 뒤 LOCATION 이력").isZero();

		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());

		assertThat(locationConsentVersionOf(email)).as("위치 동의 버전").isEqualTo(1);
		assertThat(locationRows(email)).as("LOCATION 이력").isEqualTo(1);
		me(email).andExpect(jsonPath("$.locationConsentRequired").value(false));
		assertThatCode(() -> checkLocationConsent.requireConsent(idOf(email))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("#506-S16 위치정보 동의를 철회하면 204이고 위치 동의 버전이 null이 되어 locationConsentRequired가 true이고 위치 기능 확인에서 막힌다. 동의 이력은 남는다")
	void revoke() throws Exception {
		String email = signUp(true);
		Cookie cookie = cookie(email);

		mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie))
			.andExpect(status().isNoContent());

		assertThat(locationConsentVersionOf(email)).as("위치 동의 버전").isNull();
		assertThat(locationRows(email)).as("가입 때 남긴 LOCATION 이력").isEqualTo(1);
		me(email).andExpect(jsonPath("$.locationConsentRequired").value(true));
		assertThatThrownBy(() -> checkLocationConsent.requireConsent(idOf(email)))
			.isInstanceOf(LocationConsentRequiredException.class);
	}

	@Test
	@DisplayName("#597-S5 위치 동의 세대는 동의할 때마다 1씩 오르고 철회해도 내려가지 않는다. 동의하지 않은 회원은 0이고, 동의 조회(#678)가 지금 세대를 돌려준다 (#774)")
	void consentRevision() throws Exception {
		String without = signUp(false);
		String email = signUp(true);
		Cookie cookie = cookie(email);

		assertThat(revisionOf(without)).as("동의하지 않은 회원").isZero();
		assertThat(revisionOf(email)).as("가입 때 동의").isEqualTo(1);

		mockMvc.perform(delete("/api/v1/members/me/consents/location").cookie(cookie))
			.andExpect(status().isNoContent());
		assertThat(revisionOf(email)).as("철회 뒤").isEqualTo(1);
		assertThat(getLocationConsent.get(new GetLocationConsentQuery(idOf(email))).consented()).isFalse();

		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());
		assertThat(revisionOf(email)).as("다시 동의").isEqualTo(2);
		agree(cookie, "{\"version\":1}").andExpect(status().isNoContent());
		assertThat(revisionOf(email)).as("동의한 상태에서 한 번 더 동의").isEqualTo(3);

		// 거절된 동의는 세대를 올리지 않는다
		agree(cookie, "{\"version\":0}").andExpect(status().isConflict());
		assertThat(revisionOf(email)).as("거절된 동의 뒤").isEqualTo(3);
		var result = getLocationConsent.get(new GetLocationConsentQuery(idOf(email)));
		assertThat(result.consented()).isTrue();
		assertThat(result.revision()).isEqualTo(3);
	}

	// 필수 3개와 함께 가입한다. location이 true면 위치정보에도 동의한다
	private String signUp(boolean location) throws Exception {
		String email = "location-" + UUID.randomUUID() + "@example.com";
		String agreed = location ? "\"TERMS_OF_SERVICE\",\"PRIVACY\",\"AGE_14\",\"LOCATION\""
				: "\"TERMS_OF_SERVICE\",\"PRIVACY\",\"AGE_14\"";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s",
				 "consent":{"version":1,"agreed":[%s]}}
				""".formatted(email, signUpTokens.issue(email), agreed)))
			.andExpect(status().isCreated());
		return email;
	}

	private Cookie cookie(String email) throws Exception {
		MvcResult login = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
			.content("{\"email\":\"%s\",\"password\":\"correct-password\"}".formatted(email)))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private ResultActions me(String email) throws Exception {
		return mockMvc.perform(get("/api/v1/members/me").cookie(cookie(email)));
	}

	private ResultActions agree(Cookie cookie, String body) throws Exception {
		return mockMvc.perform(post("/api/v1/members/me/consents/location").cookie(cookie)
			.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private Long idOf(String email) {
		return jdbcTemplate.queryForObject("select id from member where email = ?", Long.class, email);
	}

	private Integer locationConsentVersionOf(String email) {
		return jdbcTemplate.queryForObject("select location_consent_version from member where email = ?", Integer.class,
				email);
	}

	private long revisionOf(String email) {
		return jdbcTemplate.queryForObject("select location_consent_revision from member where email = ?", Long.class,
				email);
	}

	private long locationRows(String email) {
		return jdbcTemplate.queryForObject("""
				select count(*) from member_consent c join member m on m.id = c.member_id
				where m.email = ? and c.item = 'LOCATION'
				""", Long.class, email);
	}
}
