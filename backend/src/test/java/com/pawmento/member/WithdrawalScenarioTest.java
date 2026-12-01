package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.TestcontainersConfiguration;
import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.InviteCodeNotFoundException;
import com.pawmento.family.application.port.in.IssueInviteCodeCommand;
import com.pawmento.family.application.port.in.IssueInviteCodeUseCase;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.in.JoinFamilyUseCase;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/withdrawal.md의 1. 탈퇴 요청(#155-R1)에 있다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@AutoConfigureMockMvc
class WithdrawalScenarioTest {

	private static final String PASSWORD = "correct-password";
	private static final String ME = "/api/v1/members/me";
	private static final String RIGHT_PASSWORD = "{\"password\":\"" + PASSWORD + "\"}";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private IssueTokenPort issueTokenPort;

	@Autowired
	private CreatePetUseCase createPet;

	@Autowired
	private IssueInviteCodeUseCase issueInviteCode;

	@Autowired
	private JoinFamilyUseCase joinFamily;

	@Autowired
	private PlatformTransactionManager transactionManager;

	@Test
	@DisplayName("#155-S1 비밀번호를 다시 넣고 탈퇴하면 204와 쿠키 삭제를 받고, 회원은 WITHDRAWN·탈퇴 시각·세대 2로 바뀌며 행은 남는다")
	void withdrawKeepsRow() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		Cookie cookie = login(email);
		Instant before = Instant.now();

		mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD))
			.andExpect(status().isNoContent())
			.andExpect(header().string(HttpHeaders.SET_COOKIE,
					allOf(containsString(AccessTokenCookie.NAME + "="), containsString("Max-Age=0"))));

		Map<String, Object> row = memberRow(memberId);
		assertThat(row.get("status")).isEqualTo("WITHDRAWN");
		assertThat(((Timestamp) row.get("withdrawn_at")).toInstant())
			.isBetween(before.minus(Duration.ofSeconds(1)), Instant.now().plus(Duration.ofSeconds(1)));
		assertThat(row.get("auth_version")).isEqualTo(2);
		assertThat(row.get("email")).isEqualTo(email);
	}

	@Test
	@DisplayName("#155-S2 탈퇴 전에 받은 토큰은 만료 전이라도 401이고, 복구 안내가 생기기 전까지 다시 로그인해도 401이다")
	void tokenBeforeWithdrawalIsRejected() throws Exception {
		String email = uniqueEmail();
		signUp(email);
		Cookie cookie = login(email);
		mockMvc.perform(get(ME).cookie(cookie)).andExpect(status().isOk());

		mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD)).andExpect(status().isNoContent());

		mockMvc.perform(get(ME).cookie(cookie)).andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s"}
						""".formatted(email, PASSWORD)))
			.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("#155-S3 쿠키가 없으면 401, Content-Type: application/json이 없으면 415이고 상태가 바뀌지 않는다")
	void loginAndJsonRequired() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		Cookie cookie = login(email);

		mockMvc.perform(delete(ME).contentType(MediaType.APPLICATION_JSON).content(RIGHT_PASSWORD))
			.andExpect(status().isUnauthorized());
		mockMvc.perform(delete(ME).cookie(cookie).content(RIGHT_PASSWORD))
			.andExpect(status().isUnsupportedMediaType());

		Map<String, Object> row = memberRow(memberId);
		assertThat(row.get("status")).isEqualTo("ACTIVE");
		assertThat(row.get("withdrawn_at")).isNull();
		assertThat(row.get("auth_version")).isEqualTo(1);
		mockMvc.perform(get(ME).cookie(cookie)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#155-S27 비밀번호가 있으면 비밀번호를, 소셜로만 가입했으면 가입 이메일을 다시 넣어야 탈퇴되고, 틀리면 400이고 상태가 바뀌지 않는다")
	void confirmIdentityBeforeWithdrawal() throws Exception {
		String email = uniqueEmail();
		Long local = signUp(email);
		Cookie localCookie = login(email);
		mockMvc.perform(withdraw(localCookie, "{\"password\":\"wrong-password\"}"))
			.andExpect(status().isBadRequest());
		assertThat(memberRow(local).get("status")).isEqualTo("ACTIVE");

		// 소셜로만 가입한 회원(비밀번호 없음). 제공자 호출 없이 행과 토큰만 만든다
		String socialEmail = uniqueEmail();
		Long social = jdbcTemplate.queryForObject(
				"insert into member (email, nickname, tag, role, created_at) values (?, ?, '0001', 'USER', now()) returning id",
				Long.class, socialEmail, "소셜" + UUID.randomUUID().toString().substring(0, 6));
		Cookie socialCookie = new Cookie(AccessTokenCookie.NAME, issueTokenPort.issue(social, MemberRole.USER, 1));

		mockMvc.perform(withdraw(socialCookie, "{\"email\":\"other-" + socialEmail + "\"}"))
			.andExpect(status().isBadRequest());
		assertThat(memberRow(social).get("status")).isEqualTo("ACTIVE");

		// 대소문자·앞뒤 공백은 가입할 때처럼 맞춰 본다
		mockMvc.perform(withdraw(socialCookie, "{\"email\":\" " + socialEmail.toUpperCase() + " \"}"))
			.andExpect(status().isNoContent());
		assertThat(memberRow(social).get("status")).isEqualTo("WITHDRAWN");
	}

	@Test
	@DisplayName("#155-S1 [동시성] 탈퇴가 회원 행 잠금을 기다리는 사이 커밋된 닉네임 변경을 탈퇴 저장이 되돌리지 않는다")
	void withdrawalKeepsConcurrentChange() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		Cookie cookie = login(email);
		String changedNickname = "바뀜" + UUID.randomUUID().toString().substring(0, 6);

		// 다른 요청이 회원 행을 바꾸고 아직 커밋하지 않은 상태를 만든다
		TransactionStatus other = transactionManager.getTransaction(TransactionDefinition.withDefaults());
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			jdbcTemplate.update("update member set nickname = ? where id = ?", changedNickname, memberId);
			Future<Integer> withdrawal = executor.submit(
					() -> mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD)).andReturn().getResponse().getStatus());
			awaitLockWait();
			transactionManager.commit(other);

			assertThat(withdrawal.get(10, TimeUnit.SECONDS)).isEqualTo(204);
		}
		finally {
			if (!other.isCompleted()) {
				transactionManager.rollback(other);
			}
			executor.shutdownNow();
		}

		Map<String, Object> row = jdbcTemplate.queryForMap("select nickname, status from member where id = ?", memberId);
		assertThat(row.get("status")).isEqualTo("WITHDRAWN");
		assertThat(row.get("nickname")).isEqualTo(changedNickname);
	}

	@Test
	@DisplayName("#155-S21 다른 회원의 반려동물에 가족으로 있던 회원이 탈퇴하면 그 가족에서 빠지고, 그 회원이 만든 초대 코드는 404이며 소유주가 만든 코드는 그대로 쓸 수 있다")
	void withdrawalLeavesOtherFamilies() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		Cookie cookie = login(email);
		// 소유주 E는 회원 행 없이 id만 쓴다. 가족 테이블은 회원을 FK로 참조하지 않는다 (FamilyLeaveScenarioTest와 같다)
		long owner = uniqueMemberId();
		long pet = createPet.create(new CreatePetCommand(owner, "하루", "DOG", null, null)).petId();
		joinFamily.join(new JoinFamilyCommand(memberId, issueInviteCode.issue(new IssueInviteCodeCommand(owner, pet)).code()));
		String memberCode = issueInviteCode.issue(new IssueInviteCodeCommand(memberId, pet)).code();
		String ownerCode = issueInviteCode.issue(new IssueInviteCodeCommand(owner, pet)).code();
		assertThat(memberships(pet, memberId)).isEqualTo(1);

		mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD)).andExpect(status().isNoContent());

		assertThat(memberships(pet, memberId)).isZero();
		assertThatThrownBy(() -> joinFamily.join(new JoinFamilyCommand(uniqueMemberId(), memberCode)))
			.isInstanceOf(InviteCodeNotFoundException.class);
		long newcomer = uniqueMemberId();
		joinFamily.join(new JoinFamilyCommand(newcomer, ownerCode));
		assertThat(memberships(pet, newcomer)).isEqualTo(1);
	}

	@Test
	@DisplayName("#155-S21 [동시성] 탈퇴가 회원 행을 잠근 사이 온 같은 회원의 가족 가입은 탈퇴 커밋을 기다렸다가 403이고 가족 줄이 남지 않는다")
	void joinDuringWithdrawalIsRejected() throws Exception {
		Long memberId = signUp(uniqueEmail());
		long owner = uniqueMemberId();
		long pet = createPet.create(new CreatePetCommand(owner, "하루", "DOG", null, null)).petId();
		String code = issueInviteCode.issue(new IssueInviteCodeCommand(owner, pet)).code();

		// 탈퇴가 회원 행을 잠그고 탈퇴 대기로 바꾼 뒤 아직 커밋하지 않은 상태를 만든다
		TransactionStatus withdrawal = transactionManager.getTransaction(TransactionDefinition.withDefaults());
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			jdbcTemplate.update("update member set status = 'WITHDRAWN', withdrawn_at = now(), auth_version = auth_version + 1 "
					+ "where id = ?", memberId);
			Future<?> joining = executor.submit(() -> joinFamily.join(new JoinFamilyCommand(memberId, code)));
			awaitLockWait();
			transactionManager.commit(withdrawal);

			assertThatThrownBy(() -> joining.get(10, TimeUnit.SECONDS))
				.hasCauseInstanceOf(FamilyAccessDeniedException.class);
		}
		finally {
			if (!withdrawal.isCompleted()) {
				transactionManager.rollback(withdrawal);
			}
			executor.shutdownNow();
		}

		assertThat(memberships(pet, memberId)).isZero();
	}

	private long memberships(long pet, long member) {
		return jdbcTemplate.queryForObject(
				"select count(*) from pet_family_members where pet_id = ? and member_id = ?", Long.class, pet, member);
	}

	private long uniqueMemberId() {
		return ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE / 2);
	}

	private RequestBuilder withdraw(Cookie cookie, String body) {
		return delete(ME).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body);
	}

	private Map<String, Object> memberRow(Long memberId) {
		return jdbcTemplate.queryForMap("select email, status, withdrawn_at, auth_version from member where id = ?", memberId);
	}

	// 다른 스레드의 요청이 회원 행 잠금을 기다리기 시작할 때까지 기다린다
	private void awaitLockWait() throws InterruptedException {
		for (int i = 0; i < 100; i++) {
			Integer waiting = jdbcTemplate.queryForObject(
					"select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
					Integer.class);
			if (waiting != null && waiting > 0) {
				return;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("다른 요청이 회원 행 잠금을 기다리지 않았다");
	}

	private Long signUp(String email) throws Exception {
		MvcResult result = mockMvc
			.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s","nickname":"%s","verificationToken":"%s"}
						""".formatted(email, PASSWORD, "탈퇴" + UUID.randomUUID().toString().substring(0, 6),
						signUpTokens.issue(email))))
			.andExpect(status().isCreated())
			.andReturn();
		Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
		return id.longValue();
	}

	private Cookie login(String email) throws Exception {
		MvcResult result = mockMvc
			.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s"}
						""".formatted(email, PASSWORD)))
			.andExpect(status().isOk())
			.andReturn();
		Cookie cookie = result.getResponse().getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	private String uniqueEmail() {
		return "withdraw-" + UUID.randomUUID() + "@example.com";
	}
}
