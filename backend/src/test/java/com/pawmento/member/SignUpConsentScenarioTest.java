package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import org.springframework.test.web.servlet.ResultActions;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/member/signup-consent.md의 1. 동의 항목과 버전(#506-R1), 2. 이메일 가입 때 동의(#506-R2)에 있다.
// 동의 전 막기(R3)는 설정으로 켜며 기본은 꺼져 있다. 여기서는 켜지 않는다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class SignUpConsentScenarioTest {

	private static final String ALL_AGREED = """
			"consent":{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}""";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#506-S1 로그인 없이 지금 동의 버전과 항목 4개를 받고, 앞의 3개는 필수, 위치정보는 선택이다")
	void policy() throws Exception {
		mockMvc.perform(get("/api/v1/consents/policy"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1))
			.andExpect(jsonPath("$.items.length()").value(4))
			.andExpect(jsonPath("$.items[*].item").value(
					org.hamcrest.Matchers.contains("TERMS_OF_SERVICE", "PRIVACY", "AGE_14", "LOCATION")))
			.andExpect(jsonPath("$.items[*].required").value(
					org.hamcrest.Matchers.contains(true, true, true, false)))
			.andExpect(jsonPath("$.items[*].version").value(org.hamcrest.Matchers.everyItem(
					org.hamcrest.Matchers.is(1))))
			.andExpect(jsonPath("$.items[0].path").value("/terms/service"))
			.andExpect(jsonPath("$.items[2].path").doesNotExist())
			.andExpect(jsonPath("$.items[3].path").value("/terms/location"));
	}

	@Test
	@DisplayName("#506-S2 동의와 함께 가입하면 동의 버전이 1이고 보낸 항목마다 이력이 남으며, 위치정보는 체크했을 때만 위치 동의 버전이 1이다")
	void signUpWithConsent() throws Exception {
		String email = newEmail();

		signUp(email, ALL_AGREED).andExpect(status().isCreated());

		assertThat(consentVersionOf(email)).isEqualTo(1);
		assertThat(locationConsentVersionOf(email)).as("위치 동의 버전").isEqualTo(1);
		List<java.util.Map<String, Object>> rows = jdbcTemplate.queryForList("""
				select c.item, c.item_version, c.agreed_at from member_consent c
				join member m on m.id = c.member_id where m.email = ? order by c.item
				""", email);
		assertThat(rows).extracting(row -> row.get("item"), row -> row.get("item_version"))
			.containsExactly(tuple("AGE_14", 1), tuple("LOCATION", 1), tuple("PRIVACY", 1),
					tuple("TERMS_OF_SERVICE", 1));
		assertThat(rows).allSatisfy(row -> assertThat(row.get("agreed_at")).isNotNull());

		// 위치정보를 빼고 필수 3개만 보내도 가입된다 (#506-R6)
		String withoutLocation = newEmail();
		signUp(withoutLocation, """
				"consent":{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14"]}""")
			.andExpect(status().isCreated());
		assertThat(consentVersionOf(withoutLocation)).isEqualTo(1);
		assertThat(locationConsentVersionOf(withoutLocation)).as("위치 동의 안 함").isNull();
		assertThat(consentRowCount(withoutLocation)).as("동의 이력").isEqualTo(3);
	}

	@Test
	@DisplayName("#506-S3 필수 항목이 빠지면 400으로 가입되지 않고, 동의를 아예 보내지 않으면 기존 회원처럼 동의 버전 없이(null) 가입되며 이력은 없다. 막기가 꺼져 있어 응답의 consentRequired는 false다")
	void missingConsent() throws Exception {
		String partial = newEmail();
		signUp(partial, """
				"consent":{"version":1,"agreed":["TERMS_OF_SERVICE","AGE_14","LOCATION"]}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("필수 약관에 모두 동의해 주세요."));
		assertThat(memberCount(partial)).as("필수 누락 회원").isZero();

		String none = newEmail();
		// 막기가 꺼져 있으면 동의가 필요해도 화면을 동의 화면으로 보내지 않는다 (#532 리뷰)
		signUp(none, null).andExpect(status().isCreated())
			.andExpect(jsonPath("$.consentRequired").value(false));
		assertThat(consentVersionOf(none)).as("동의 없이 가입한 회원의 동의 버전").isNull();
		assertThat(consentRowCount(none)).as("동의 이력").isZero();
	}

	@Test
	@DisplayName("#506-S4 화면이 지금과 다른 동의 버전을 보내면 지금은 없는 항목 이름이 있어도 409 CONSENT_OUTDATED로 가입되지 않는다")
	void outdatedConsent() throws Exception {
		String email = newEmail();

		signUp(email, """
				"consent":{"version":0,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}""")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONSENT_OUTDATED"))
			.andExpect(jsonPath("$.message").value("약관이 바뀌었습니다. 다시 확인해 주세요."));
		assertThat(memberCount(email)).isZero();

		// 옛 화면이 지금은 없는 항목 이름을 보내도 이름 해석(400)보다 버전 확인(409)이 먼저다
		String oldItems = newEmail();
		signUp(oldItems, """
				"consent":{"version":0,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14","OLD_MARKETING"]}""")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONSENT_OUTDATED"));
		assertThat(memberCount(oldItems)).isZero();
	}

	// consent가 null이면 이 기능 전의 화면처럼 동의 필드 없이 보낸다
	private ResultActions signUp(String email, String consent) throws Exception {
		String body = """
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s"%s}
				""".formatted(email, signUpTokens.issue(email), consent == null ? "" : "," + consent);
		return mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private String newEmail() {
		return "consent-" + UUID.randomUUID() + "@example.com";
	}

	private Integer consentVersionOf(String email) {
		return jdbcTemplate.queryForObject("select consent_version from member where email = ?", Integer.class, email);
	}

	private Integer locationConsentVersionOf(String email) {
		return jdbcTemplate.queryForObject("select location_consent_version from member where email = ?", Integer.class,
				email);
	}

	private long consentRowCount(String email) {
		return jdbcTemplate.queryForObject("""
				select count(*) from member_consent c join member m on m.id = c.member_id where m.email = ?
				""", Long.class, email);
	}

	private long memberCount(String email) {
		return jdbcTemplate.queryForObject("select count(*) from member where email = ?", Long.class, email);
	}
}
