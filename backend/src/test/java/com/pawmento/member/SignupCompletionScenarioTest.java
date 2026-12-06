package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.pawmento.member.application.port.in.ListSignupCompletionsQuery;
import com.pawmento.member.application.port.in.ListSignupCompletionsUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/admin/activation-metrics.md의 #751-S1 중 member가 맡는 가입 완료 판정이다 (#815).
// 동의 막기가 꺼진 기본 설정이다. 막기가 켜진 경우(소셜 첫 가입·동의 없는 이메일 가입의 PENDING)는 ConsentGateScenarioTest가 맡는다
@PawmentoSpringTest
@AutoConfigureMockMvc
class SignupCompletionScenarioTest {

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private ListSignupCompletionsUseCase signupCompletions;

	@Test
	@DisplayName("#751-S1 동의와 함께 이메일로 가입했거나 막기가 꺼졌을 때 동의 없이 가입한 회원은 가입 시각에 완료로 센다. 조회는 [from, toExclusive) 안의 완료 시각만 돌려주고 판별할 수 없는 회원은 뺀다 (#815)")
	void completedAtSignupAndListedByRange() throws Exception {
		String withConsent = signUp(true);
		String withoutConsent = signUp(false);

		for (String email : List.of(withConsent, withoutConsent)) {
			assertThat(completionOf(email)).as(email).isEqualTo("COMPLETED");
			assertThat(completedAtOf(email)).as(email).isEqualTo(createdAtOf(email));
		}
		Instant first = completedAtOf(withConsent);
		Instant second = completedAtOf(withoutConsent);
		Instant to = second.plus(1, ChronoUnit.MICROS);
		assertThat(signupCompletions.list(new ListSignupCompletionsQuery(first, to))).contains(first, second);
		assertThat(signupCompletions.list(new ListSignupCompletionsQuery(first, second)))
			.as("끝 경계는 빼고 센다").contains(first).doesNotContain(second);

		// 판별할 수 없는 회원(이 기능 전 회원)은 시각이 있어도 빠진다
		jdbcTemplate.update("update member set signup_completion = 'UNKNOWN' where email = ?", withoutConsent);
		assertThat(signupCompletions.list(new ListSignupCompletionsQuery(first, to))).doesNotContain(second);
		assertThatThrownBy(() -> new ListSignupCompletionsQuery(to, first)).isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("#751-S1 [이관] 이 기능 전 회원은 동의와 함께 가입한 회원만 가입 시각에 완료로 채우고, 동의를 기다리던 소셜 회원은 PENDING, 나머지는 판별할 수 없어 UNKNOWN으로 남긴다. 여러 번 실행해도 같다 (#815)")
	void backfillExistingMembers() throws Exception {
		Instant created = Instant.parse("2026-12-04T14:59:00Z");
		long signedUpWithConsent = legacyMember(created, null);
		consentAt(signedUpWithConsent, created);
		long awaitingSocial = legacyMember(created, 0);
		long consentedLater = legacyMember(created, 1);
		consentAt(consentedLater, created.plusSeconds(120));

		runBackfill();
		runBackfill();

		assertThat(completionOf(signedUpWithConsent)).isEqualTo("COMPLETED");
		assertThat(completedAtOf(signedUpWithConsent)).isEqualTo(created);
		assertThat(completionOf(awaitingSocial)).isEqualTo("PENDING");
		assertThat(completionOf(consentedLater)).as("가입 당시 동의가 조건이었는지 알 수 없다").isEqualTo("UNKNOWN");
		assertThat(jdbcTemplate.queryForObject("select signup_completed_at from member where id = ?", Timestamp.class,
				consentedLater)).isNull();
	}

	private String signUp(boolean consent) throws Exception {
		String email = "signup-" + UUID.randomUUID() + "@example.com";
		String consentBody = consent ? """
				,"consent":{"version":1,"agreed":["TERMS_OF_SERVICE","PRIVACY","AGE_14"]}""" : "";
		mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content("""
				{"email":"%s","password":"correct-password","nickname":"보호자","verificationToken":"%s"%s}
				""".formatted(email, signUpTokens.issue(email), consentBody)))
			.andExpect(status().isCreated());
		return email;
	}

	// 이 기능 전 회원처럼 signup_completion이 UNKNOWN인 행을 직접 넣는다
	private long legacyMember(Instant createdAt, Integer consentVersion) {
		int suffix = ThreadLocalRandom.current().nextInt(10000);
		return jdbcTemplate.queryForObject("""
				insert into member (email, nickname, tag, role, created_at, consent_version, signup_completion)
				values (?, ?, ?, 'USER', ?, ?, 'UNKNOWN') returning id
				""", Long.class, "legacy-" + UUID.randomUUID() + "@example.com", "옛회원" + suffix,
				String.format("%04d", ThreadLocalRandom.current().nextInt(10000)), Timestamp.from(createdAt),
				consentVersion);
	}

	private void consentAt(long memberId, Instant agreedAt) {
		jdbcTemplate.update("""
				insert into member_consent (member_id, item, item_version, agreed_at)
				values (?, 'TERMS_OF_SERVICE', 1, ?), (?, 'PRIVACY', 1, ?)
				""", memberId, Timestamp.from(agreedAt), memberId, Timestamp.from(agreedAt));
	}

	private void runBackfill() throws Exception {
		jdbcTemplate.execute(new ClassPathResource("db/member-signup-completion.sql")
			.getContentAsString(StandardCharsets.UTF_8));
	}

	private String completionOf(String email) {
		return jdbcTemplate.queryForObject("select signup_completion from member where email = ?", String.class, email);
	}

	private String completionOf(long id) {
		return jdbcTemplate.queryForObject("select signup_completion from member where id = ?", String.class, id);
	}

	private Instant completedAtOf(String email) {
		return jdbcTemplate.queryForObject("select signup_completed_at from member where email = ?", Timestamp.class,
				email).toInstant();
	}

	private Instant completedAtOf(long id) {
		return jdbcTemplate.queryForObject("select signup_completed_at from member where id = ?", Timestamp.class, id)
			.toInstant();
	}

	private Instant createdAtOf(String email) {
		return jdbcTemplate.queryForObject("select created_at from member where email = ?", Timestamp.class, email)
			.toInstant();
	}
}
