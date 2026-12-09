package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.InviteCodeNotFoundException;
import com.pawmento.family.application.port.in.IssueInviteCodeCommand;
import com.pawmento.family.application.port.in.IssueInviteCodeUseCase;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.in.JoinFamilyUseCase;
import com.pawmento.family.application.port.out.SavePetInviteCodePort;
import com.pawmento.family.application.service.InviteCodes;
import com.pawmento.family.domain.PetInviteCode;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 시나리오는 docs/member/withdrawal.md의 1. 탈퇴 요청(#155-R1)과 2. 반려동물 소유권 넘기기(#155-R2)에 있다
@PawmentoSpringTest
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
	private PetRegistrationPhotos createPet;

	@Autowired
	private IssueInviteCodeUseCase issueInviteCode;

	@Autowired
	private JoinFamilyUseCase joinFamily;

	@Autowired
	private SavePetInviteCodePort saveInviteCode;

	@Autowired
	private InviteCodes inviteCodes;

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
	@DisplayName("#155-S2 탈퇴 전에 받은 토큰은 만료 전이라도 401이다")
	void tokenBeforeWithdrawalIsRejected() throws Exception {
		String email = uniqueEmail();
		signUp(email);
		Cookie cookie = login(email);
		mockMvc.perform(get(ME).cookie(cookie)).andExpect(status().isOk());

		mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD)).andExpect(status().isNoContent());

		mockMvc.perform(get(ME).cookie(cookie)).andExpect(status().isUnauthorized());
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
	@DisplayName("#155-S27 [권한] 다른 탭에서 계정이 바뀌어 창에서 확인한 회원과 로그인 회원이 다르면 비밀번호가 맞아도 403이고, 두 회원의 상태와 소유권·가족 관계가 그대로다")
	void withdrawalRejectsSwitchedAccount() throws Exception {
		Long owner = signUp(uniqueEmail());
		String familyEmail = uniqueEmail();
		Long family = signUp(familyEmail);
		long pet = createPet.createReadyPet(owner, "보리", "DOG", null).petId();
		joinFamily.join(new JoinFamilyCommand(family, issueInviteCode.issue(new IssueInviteCodeCommand(owner, pet)).code()));
		// 소유주 탭에서 탈퇴 창을 연 뒤, 다른 탭에서 같은 비밀번호의 가족 계정으로 로그인이 바뀌었다
		Cookie switched = login(familyEmail);

		mockMvc.perform(withdrawAs(owner, switched, RIGHT_PASSWORD))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("FORBIDDEN"));

		for (Long member : List.of(owner, family)) {
			Map<String, Object> row = memberRow(member);
			assertThat(row.get("status")).as("status of %s", member).isEqualTo("ACTIVE");
			assertThat(row.get("auth_version")).as("auth_version of %s", member).isEqualTo(1);
		}
		assertThat(ownerOf(pet)).isEqualTo(owner);
		assertThat(memberships(pet, family)).isEqualTo(1);
		mockMvc.perform(get(ME).cookie(switched)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("#155-S21 다른 회원의 반려동물에 가족으로 있던 회원이 탈퇴하면 그 가족에서 빠지고, 그 회원이 만든 초대 코드는 404이며 소유주가 만든 코드는 그대로 쓸 수 있다")
	void withdrawalLeavesOtherFamilies() throws Exception {
		String email = uniqueEmail();
		Long memberId = signUp(email);
		Cookie cookie = login(email);
		// 소유주 E는 회원 행 없이 id만 쓴다. 가족 테이블은 회원을 FK로 참조하지 않는다 (FamilyLeaveScenarioTest와 같다)
		long owner = uniqueMemberId();
		long pet = createPet.createReadyPet(owner, "하루", "DOG", null).petId();
		joinFamily.join(new JoinFamilyCommand(memberId, issueInviteCode.issue(new IssueInviteCodeCommand(owner, pet)).code()));
		String ownerCode = issueInviteCode.issue(new IssueInviteCodeCommand(owner, pet)).code();
		// 새 발급은 예전 코드를 지우므로(#1079), 가족이 만들던 때의 코드는 소유주 발급 뒤에 넣는다
		String memberCode = legacyCode(pet, memberId);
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
		long pet = createPet.createReadyPet(owner, "하루", "DOG", null).petId();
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

	@Test
	@DisplayName("#155-S4 고른 가족 C에게 넘기면 204이고 C가 소유주, A는 구성원이 아니고 B는 그대로 가족이며, A가 발급한 코드는 404이고 B가 발급한 코드는 쓸 수 있다")
	void handOverToChosenFamily() throws Exception {
		String email = uniqueEmail();
		Long a = signUp(email);
		Cookie cookie = login(email);
		long pet = ownedPet(a);
		long b = uniqueMemberId();
		long c = uniqueMemberId();
		joinAs(b, a, pet);
		joinAs(c, a, pet);
		String aCode = issueInviteCode.issue(new IssueInviteCodeCommand(a, pet)).code();
		String bCode = legacyCode(pet, b);

		mockMvc.perform(withdraw(cookie, transfersBody(pet, c))).andExpect(status().isNoContent());

		assertThat(ownerOf(pet)).isEqualTo(c);
		assertThat(memberships(pet, c)).as("받은 사람은 가족 줄이 없다").isZero();
		assertThat(memberships(pet, a)).as("탈퇴자").isZero();
		assertThat(memberships(pet, b)).as("다른 가족").isEqualTo(1);
		assertThatThrownBy(() -> joinFamily.join(new JoinFamilyCommand(uniqueMemberId(), aCode)))
			.isInstanceOf(InviteCodeNotFoundException.class);
		long newcomer = uniqueMemberId();
		joinFamily.join(new JoinFamilyCommand(newcomer, bCode));
		assertThat(memberships(pet, newcomer)).isEqualTo(1);
	}

	@Test
	@DisplayName("#155-S5 가족이 없는 반려동물은 탈퇴해도 소유주가 그대로이고 A가 발급한 코드는 404이며, 복구하면 그대로 A의 반려동물이다")
	void petWithoutFamilyStaysWithWithdrawnOwner() throws Exception {
		String email = uniqueEmail();
		Long a = signUp(email);
		Cookie cookie = login(email);
		long pet = ownedPet(a);
		String aCode = issueInviteCode.issue(new IssueInviteCodeCommand(a, pet)).code();

		mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD)).andExpect(status().isNoContent());

		assertThat(ownerOf(pet)).isEqualTo(a);
		assertThatThrownBy(() -> joinFamily.join(new JoinFamilyCommand(uniqueMemberId(), aCode)))
			.isInstanceOf(InviteCodeNotFoundException.class);

		MvcResult guide = mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"email":"%s","password":"%s"}
						""".formatted(email, PASSWORD)))
			.andExpect(status().isConflict())
			.andReturn();
		Cookie restore = guide.getResponse().getCookie("MEMBER_RESTORE");
		assertThat(restore).isNotNull();
		String restoreKey = JsonPath.read(guide.getResponse().getContentAsString(), "$.restoreKey");
		mockMvc.perform(post("/api/v1/auth/restore").cookie(new Cookie("MEMBER_RESTORE", restore.getValue()))
				.contentType(MediaType.APPLICATION_JSON).content("{\"restoreKey\":\"" + restoreKey + "\"}"))
			.andExpect(status().isOk());
		assertThat(ownerOf(pet)).as("복구 뒤").isEqualTo(a);
	}

	@Test
	@DisplayName("#155-S6 가족이 아닌 회원 D를 넘길 대상으로 고르면 400 VALIDATION이고 A의 상태와 반려동물의 소유주·가족이 그대로다")
	void handOverToNonFamilyIsRejected() throws Exception {
		String email = uniqueEmail();
		Long a = signUp(email);
		Cookie cookie = login(email);
		long pet = ownedPet(a);
		long b = uniqueMemberId();
		joinAs(b, a, pet);

		mockMvc.perform(withdraw(cookie, transfersBody(pet, uniqueMemberId())))
			.andExpect(status().isBadRequest())
			.andExpect(jsonPath("$.code").value("VALIDATION"));

		assertThat(memberRow(a).get("status")).isEqualTo("ACTIVE");
		assertThat(ownerOf(pet)).isEqualTo(a);
		assertThat(memberships(pet, b)).isEqualTo(1);
	}

	@Test
	@DisplayName("#155-S7 넘길 가족을 고르지 않으면 가장 먼저 가족이 된 B가 소유주가 되고 C는 그대로 가족이다")
	void earliestFamilyInheritsWhenNotChosen() throws Exception {
		String email = uniqueEmail();
		Long a = signUp(email);
		Cookie cookie = login(email);
		long pet = ownedPet(a);
		long b = uniqueMemberId();
		long c = uniqueMemberId();
		joinAs(b, a, pet);
		joinAs(c, a, pet);

		mockMvc.perform(withdraw(cookie, RIGHT_PASSWORD)).andExpect(status().isNoContent());

		assertThat(ownerOf(pet)).isEqualTo(b);
		assertThat(memberships(pet, b)).isZero();
		assertThat(memberships(pet, c)).isEqualTo(1);
	}

	@Test
	@DisplayName("#155-S19 여러 반려동물 중 하나라도 잘못 고르면 400이고, 먼저 넘긴 반려동물·탈퇴 상태·다른 반려동물의 가족 멤버십까지 모두 그대로다")
	void oneWrongTransferRollsBackEverything() throws Exception {
		String email = uniqueEmail();
		Long a = signUp(email);
		Cookie cookie = login(email);
		long bori = ownedPet(a);
		long haneul = ownedPet(a);
		long c = uniqueMemberId();
		long f = uniqueMemberId();
		joinAs(c, a, bori);
		joinAs(f, a, haneul);
		// A가 다른 회원의 반려동물에 가족으로 있다 (#155-S21이 지울 줄)
		long otherOwner = uniqueMemberId();
		long other = createPet.createReadyPet(otherOwner, "구름", "CAT", null).petId();
		joinAs(a, otherOwner, other);

		mockMvc.perform(withdraw(cookie, """
				{"password":"%s","transfers":[{"petId":%d,"toMemberId":%d},{"petId":%d,"toMemberId":%d}]}
				""".formatted(PASSWORD, bori, c, haneul, uniqueMemberId())))
			.andExpect(status().isBadRequest());

		assertThat(ownerOf(bori)).as("먼저 넘긴 반려동물").isEqualTo(a);
		assertThat(memberships(bori, c)).as("먼저 넘긴 반려동물의 받을 가족").isEqualTo(1);
		assertThat(ownerOf(haneul)).isEqualTo(a);
		Map<String, Object> row = memberRow(a);
		assertThat(row.get("status")).isEqualTo("ACTIVE");
		assertThat(row.get("auth_version")).isEqualTo(1);
		assertThat(memberships(other, a)).as("다른 반려동물의 가족 멤버십").isEqualTo(1);
	}

	@Test
	@DisplayName("#155-S7 [동시성] B가 콩이를 자동으로 넘기는 탈퇴와 가장 먼저 가족이 된 A의 탈퇴가 겹쳐도 둘 다 204이고, 콩이는 탈퇴하지 않은 가족 C의 소유가 된다")
	void concurrentWithdrawalsDoNotLeavePetWithWithdrawnHeir() throws Exception {
		String aEmail = uniqueEmail();
		Long a = signUp(aEmail);
		Cookie aCookie = login(aEmail);
		String bEmail = uniqueEmail();
		Long b = signUp(bEmail);
		Cookie bCookie = login(bEmail);
		long kong = ownedPet(b);
		long c = uniqueMemberId();
		joinAs(a, b, kong);
		joinAs(c, b, kong);

		List<Integer> statuses = withdrawTogether(withdraw(aCookie, RIGHT_PASSWORD), withdraw(bCookie, RIGHT_PASSWORD));

		assertThat(statuses).containsExactly(204, 204);
		assertThat(ownerOf(kong)).as("탈퇴하지 않은 가족").isEqualTo(c);
		assertThat(memberships(kong, c)).isZero();
		assertThat(memberships(kong, a)).isZero();
	}

	@Test
	@DisplayName("#155-S19 [동시성] 서로의 반려동물 가족인 A와 B가 동시에 탈퇴해도 교착 없이 둘 다 204이고, 두 사람 모두 어떤 가족에도 남지 않는다")
	void mutualFamilyWithdrawalsDoNotDeadlock() throws Exception {
		String aEmail = uniqueEmail();
		Long a = signUp(aEmail);
		Cookie aCookie = login(aEmail);
		String bEmail = uniqueEmail();
		Long b = signUp(bEmail);
		Cookie bCookie = login(bEmail);
		long bori = ownedPet(a);
		long haneul = ownedPet(b);
		joinAs(b, a, bori);
		joinAs(a, b, haneul);

		List<Integer> statuses = withdrawTogether(withdraw(aCookie, RIGHT_PASSWORD), withdraw(bCookie, RIGHT_PASSWORD));

		assertThat(statuses).containsExactly(204, 204);
		assertThat(memberRow(a).get("status")).isEqualTo("WITHDRAWN");
		assertThat(memberRow(b).get("status")).isEqualTo("WITHDRAWN");
		for (long pet : List.of(bori, haneul)) {
			assertThat(memberships(pet, a)).as("A의 가족 줄: %d", pet).isZero();
			assertThat(memberships(pet, b)).as("B의 가족 줄: %d", pet).isZero();
			assertThat(ownerOf(pet)).as("소유주: %d", pet).isIn(a, b);
		}
	}

	// 테스트가 탈퇴 차례 잠금(advisory lock)을 먼저 잡고, 두 탈퇴가 모두 그 앞에서 기다리게 한 뒤 함께 풀어 준다
	private List<Integer> withdrawTogether(RequestBuilder first, RequestBuilder second) throws Exception {
		TransactionStatus holder = transactionManager.getTransaction(TransactionDefinition.withDefaults());
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			// WithdrawalSerialAdapter.WITHDRAWAL_LOCK_KEY와 같은 번호
			jdbcTemplate.execute("select pg_advisory_xact_lock(155001)");
			Future<Integer> one = executor.submit(() -> mockMvc.perform(first).andReturn().getResponse().getStatus());
			Future<Integer> two = executor.submit(() -> mockMvc.perform(second).andReturn().getResponse().getStatus());
			awaitLockWaiters(2);
			transactionManager.commit(holder);
			return List.of(one.get(10, TimeUnit.SECONDS), two.get(10, TimeUnit.SECONDS));
		}
		finally {
			if (!holder.isCompleted()) {
				transactionManager.rollback(holder);
			}
			executor.shutdownNow();
		}
	}

	private long ownedPet(Long ownerId) {
		return createPet.createReadyPet(ownerId, "보리" + UUID.randomUUID().toString().substring(0, 4),
				"DOG", null).petId();
	}

	// 소유주가 발급한 코드로 가족이 된다. 먼저 부른 회원이 먼저 가족이 된다
	private void joinAs(long memberId, long ownerId, long petId) {
		joinFamily.join(new JoinFamilyCommand(memberId, issueInviteCode.issue(new IssueInviteCodeCommand(ownerId, petId)).code()));
	}

	private long ownerOf(long petId) {
		return jdbcTemplate.queryForObject("select owner_member_id from pets where id = ?", Long.class, petId);
	}

	private String transfersBody(long petId, long toMemberId) {
		return """
				{"password":"%s","transfers":[{"petId":%d,"toMemberId":%d}]}
				""".formatted(PASSWORD, petId, toMemberId);
	}

	// #1079 전에는 가족도 코드를 만들었다. 그때 남은 코드처럼 발급자를 정해 저장소에 직접 넣는다
	private String legacyCode(long pet, long issuer) {
		String code = inviteCodes.newCode();
		saveInviteCode.save(PetInviteCode.issue(pet, inviteCodes.hash(code), issuer, Instant.now()));
		return code;
	}

	private long memberships(long pet, long member) {
		return jdbcTemplate.queryForObject(
				"select count(*) from pet_family_members where pet_id = ? and member_id = ?", Long.class, pet, member);
	}

	private long uniqueMemberId() {
		return ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE / 2);
	}

	// 탈퇴 창처럼 로그인한 회원의 id를 본문에 함께 싣는다 (#155-S27)
	private RequestBuilder withdraw(Cookie cookie, String body) throws Exception {
		return withdrawAs(memberIdOf(cookie), cookie, body);
	}

	private RequestBuilder withdrawAs(long confirmedMemberId, Cookie cookie, String body) {
		return delete(ME).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
			.content("{\"memberId\":" + confirmedMemberId + "," + body.strip().substring(1));
	}

	private long memberIdOf(Cookie cookie) throws Exception {
		String me = mockMvc.perform(get(ME).cookie(cookie)).andExpect(status().isOk()).andReturn().getResponse()
			.getContentAsString();
		return ((Number) JsonPath.read(me, "$.id")).longValue();
	}

	private Map<String, Object> memberRow(Long memberId) {
		return jdbcTemplate.queryForMap("select email, status, withdrawn_at, auth_version from member where id = ?", memberId);
	}

	// 다른 스레드의 요청이 잠금을 기다리기 시작할 때까지 기다린다
	private void awaitLockWait() throws InterruptedException {
		awaitLockWaiters(1);
	}

	private void awaitLockWaiters(int count) throws InterruptedException {
		for (int i = 0; i < 100; i++) {
			// 같은 트랜잭션 안에서는 pg_stat_activity가 처음 읽은 값으로 고정된다. 조회할 때마다 새로 읽게 한다
			jdbcTemplate.queryForObject("select pg_stat_clear_snapshot()", Object.class);
			Integer waiting = jdbcTemplate.queryForObject(
					"select count(*) from pg_stat_activity where datname = current_database() and wait_event_type = 'Lock'",
					Integer.class);
			if (waiting != null && waiting >= count) {
				return;
			}
			Thread.sleep(50);
		}
		throw new AssertionError("다른 요청 " + count + "개가 잠금을 기다리지 않았다");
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
