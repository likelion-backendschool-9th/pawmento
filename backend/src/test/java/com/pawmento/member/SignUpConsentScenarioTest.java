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
	@DisplayName("#506-S1 로그인 없이 지금 동의 버전과 필수 항목 4개, 항목별 버전과 본문 주소를 받는다")
	void policy() throws Exception {
		mockMvc.perform(get("/api/v1/consents/policy"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.version").value(1))
			.andExpect(jsonPath("$.items.length()").value(4))
			.andExpect(jsonPath("$.items[*].item").value(
					org.hamcrest.Matchers.contains("TERMS_OF_SERVICE", "PRIVACY", "AGE_14", "LOCATION")))
			.andExpect(jsonPath("$.items[*].required").value(org.hamcrest.Matchers.everyItem(
					org.hamcrest.Matchers.is(true))))
			.andExpect(jsonPath("$.items[*].version").value(org.hamcrest.Matchers.everyItem(
					org.hamcrest.Matchers.is(1))))
			.andExpect(jsonPath("$.items[0].path").value("/terms/service"))
			.andExpect(jsonPath("$.items[2].path").doesNotExist())
			.andExpect(jsonPath("$.items[3].path").value("/terms/location"));
	}

	@Test
	@DisplayName("#506-S2 필수 동의 4개와 함께 가입하면 회원의 동의 버전이 1이고 항목마다 버전·시각이 이력으로 남는다")
	void signUpWithConsent() throws Exception {
		String email = newEmail();

		signUp(email, ALL_AGREED).andExpect(status().isCreated());

		assertThat(consentVersionOf(email)).isEqualTo(1);
		List<java.util.Map<String, Object>> rows = jdbcTemplate.queryForList("""
				select c.item, c.item_version, c.agreed_at from member_consent c
				join member m on m.id = c.member_id where m.email = ? order by c.item
				""", email);
		assertThat(rows).extracting(row -> row.get("item"), row -> row.get("item_version"))
			.containsExactly(tuple("AGE_14", 1), tuple("LOCATION", 1), tuple("PRIVACY", 1),
					tuple("TERMS_OF_SERVICE", 1));
		assertThat(rows).allSatisfy(row -> assertThat(row.get("agreed_at")).isNotNull());
	}

	@Test
	@DisplayName("#506-S3 필수 항목이 빠지면 400으로 가입되지 않고, 동의를 아예 보내지 않으면 동의 대기(0)로 가입되며 이력은 없다")
	void missingConsent() throws Exception {
		String partial = newEmail();
		signUp(partial, """
				"consent":{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14"]}""")
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"))
			.andExpect(jsonPath("$.message").value("필수 약관에 모두 동의해 주세요."));
		assertThat(memberCount(partial)).as("필수 누락 회원").isZero();

		String none = newEmail();
		signUp(none, null).andExpect(status().isCreated());
		assertThat(consentVersionOf(none)).as("동의 없이 가입한 회원의 동의 버전").isZero();
		assertThat(jdbcTemplate.queryForObject("""
				select count(*) from member_consent c join member m on m.id = c.member_id where m.email = ?
				""", Long.class, none)).as("동의 이력").isZero();
	}

	@Test
	@DisplayName("#506-S4 화면이 지금과 다른 동의 버전을 보내면 409 CONSENT_OUTDATED로 가입되지 않는다")
	void outdatedConsent() throws Exception {
		String email = newEmail();

		signUp(email, """
				"consent":{"version":2,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14","LOCATION"]}""")
			.andExpect(status().isConflict())
			.andExpect(jsonPath("$.code").value("CONSENT_OUTDATED"))
			.andExpect(jsonPath("$.message").value("약관이 바뀌었습니다. 다시 확인해 주세요."));

		assertThat(memberCount(email)).isZero();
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

	private long memberCount(String email) {
		return jdbcTemplate.queryForObject("select count(*) from member where email = ?", Long.class, email);
	}
}
