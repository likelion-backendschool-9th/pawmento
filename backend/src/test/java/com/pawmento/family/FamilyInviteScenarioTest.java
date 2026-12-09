package com.pawmento.family;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.equalTo;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pawmento.support.PetRegistrationPhotos;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.family.application.exception.AlreadyFamilyException;
import com.pawmento.family.application.exception.InviteCodeNotFoundException;
import com.pawmento.family.application.port.in.CheckPetAccessQuery;
import com.pawmento.family.application.port.in.CheckPetAccessUseCase;
import com.pawmento.family.application.port.in.IssueInviteCodeCommand;
import com.pawmento.family.application.port.in.IssueInviteCodeUseCase;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.in.JoinFamilyUseCase;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.application.service.InviteCodes;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.pet.application.port.in.DeletePetCommand;
import com.pawmento.pet.application.port.in.DeletePetUseCase;
import com.pawmento.pet.application.port.in.LockPetOwnerQuery;
import com.pawmento.pet.application.port.in.LockPetOwnerUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.TestClock;

// 시나리오는 docs/family/membership.md의 #133-S2~S5, S19다. 실제 PostgreSQL로 HTTP·잠금·동시 요청을 확인한다
// 테스트 메서드에는 트랜잭션을 두지 않는다. 각 요청이 실제처럼 따로 커밋해야 동시성을 볼 수 있다
@PawmentoSpringTest
@AutoConfigureMockMvc
class FamilyInviteScenarioTest {

	// 2026-11-24 12:00 Asia/Seoul
	private static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private TestClock clock;

	@Autowired
	private PetRegistrationPhotos createPet;

	@Autowired
	private LockPetOwnerUseCase lockPetOwners;

	@Autowired
	private CheckPetAccessUseCase access;

	@Autowired
	private IssueInviteCodeUseCase issue;

	@Autowired
	private JoinFamilyUseCase join;

	@Autowired
	private InviteCodes inviteCodes;

	@Autowired
	private DeletePetUseCase deletePet;

	// 평소엔 진짜 저장소를 그대로 부르고, S19의 저장 실패 테스트에서만 한 번 실패시킨다
	// FamilyPersistenceAdapter가 조회·저장 포트를 함께 구현해서, 공통 spy(LoadPetFamilyMemberPort)가 감싼 같은 빈을 받는다
	@Autowired
	private SavePetFamilyMemberPort saveFamily;

	@BeforeEach
	void resetClock() {
		clock.setInstant(NOW);
	}

	@Test
	@DisplayName("#133-S2 소유주와 가족의 발급은 201이고 DB에 해시만 남는다. 관계없는 회원은 403, 없는 반려동물은 404, 비로그인은 401, petId 누락은 400이다")
	void issueInviteCode() throws Exception {
		long owner = uniqueMemberId();
		long family = uniqueMemberId();
		long pet = pet(owner);
		saveFamily.save(PetFamilyMember.join(pet, family, NOW));

		String body = issueCall(owner, pet)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		String code = JsonPath.read(body, "$.code");
		String expiresAt = JsonPath.read(body, "$.expiresAt");
		int remainingValidityMs = JsonPath.read(body, "$.remainingValidityMs");
		assertThat(code).matches("[ABCDEFGHJKMNPQRSTUVWXYZ23456789]{8}");
		assertThat(Instant.parse(expiresAt)).isEqualTo(NOW.plus(Duration.ofMinutes(10)));
		assertThat(remainingValidityMs).isEqualTo((int) Duration.ofMinutes(10).toMillis());

		issueCall(family, pet).andExpect(status().isCreated());

		issueCall(uniqueMemberId(), pet)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		issueCall(owner, Long.MAX_VALUE)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		// 두 번 발급했으니 두 줄이고, 원래 코드는 어디에도 저장되지 않는다
		List<String> hashes = jdbc.queryForList(
				"select code_hash from pet_invite_codes where pet_id = ?", String.class, pet);
		assertThat(hashes).hasSize(2).allSatisfy(hash -> assertThat(hash).hasSize(64).isNotEqualTo(code));
		// 저장된 해시는 응답으로 준 코드의 서버 키 HMAC이다
		assertThat(hashes).contains(inviteCodes.hash(code));
		// 발급자는 코드를 만든 사람이다
		assertThat(jdbc.queryForList(
				"select issuer_member_id from pet_invite_codes where pet_id = ? order by id", Long.class, pet))
				.containsExactly(owner, family);

		mvc.perform(post("/api/v1/families/invite-codes")
				.contentType(MediaType.APPLICATION_JSON).content("{\"petId\":1}"))
				.andExpect(status().isUnauthorized());
		mvc.perform(post("/api/v1/families/invite-codes")
				.contentType(MediaType.APPLICATION_JSON).content("{}")
				.with(jwt().jwt(j -> j.subject("" + uniqueMemberId()))))
				.andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("#133-S24 발급자만 서버 기준 유효 시간을 확인하고 만료되거나 폐기된 코드는 0을 받는다")
	void checkIssuedInviteCode() throws Exception {
		long owner = uniqueMemberId();
		long family = uniqueMemberId();
		long pet = pet(owner);
		saveFamily.save(PetFamilyMember.join(pet, family, NOW));
		String ownerCode = issue(owner, pet);
		String familyCode = issue(family, pet);

		clock.setInstant(NOW.plusSeconds(30));
		checkCall(owner, pet, ownerCode).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingValidityMs").value(570_000));
		checkCall(family, pet, familyCode).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingValidityMs").value(570_000));
		checkCall(family, pet, ownerCode).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingValidityMs").value(0));
		checkCall(owner, Long.MAX_VALUE, ownerCode).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingValidityMs").value(0));
		assertThat(codeRows(pet)).isEqualTo(2);

		mvc.perform(delete("/api/v1/families/members/{memberId}", family)
				.param("petId", Long.toString(pet))
				.with(jwt().jwt(j -> j.subject(Long.toString(owner)))))
				.andExpect(status().isNoContent());
		checkCall(owner, pet, ownerCode).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingValidityMs").value(0));

		String newCode = issue(owner, pet);
		clock.setInstant(NOW.plusSeconds(630));
		checkCall(owner, pet, newCode).andExpect(status().isOk())
				.andExpect(jsonPath("$.remainingValidityMs").value(0));
		mvc.perform(post("/api/v1/families/invite-codes/check")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"petId\":%d,\"code\":\"%s\"}".formatted(pet, newCode)))
				.andExpect(status().isUnauthorized());
	}

	private ResultActions checkCall(long member, long pet, String code) throws Exception {
		return mvc.perform(post("/api/v1/families/invite-codes/check")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"petId\":%d,\"code\":\"%s\"}".formatted(pet, code))
				.with(jwt().jwt(j -> j.subject(Long.toString(member)))));
	}

	@Test
	@DisplayName("#133-S3 유효한 코드로 여러 명이 가족이 되고(200, petId·반려동물 이름·태그) 코드는 남는다. 이미 가족이 된 회원이 다시 쓰면 409, 공백 코드는 400이다")
	void joinWithCode() throws Exception {
		long owner = uniqueMemberId();
		long joiner = uniqueMemberId();
		long pet = pet(owner);
		String code = issue(owner, pet);

		// 사용자가 소문자와 공백을 섞어 입력해도 된다
		joinCall(joiner, "  " + code.toLowerCase() + " ")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.petId").value(equalTo(pet), Long.class))
				.andExpect(jsonPath("$.name").value("보리"))
				.andExpect(jsonPath("$.tag").value(
						jdbc.queryForObject("select tag from pets where id = ?", String.class, pet)));
		assertThat(access.check(new CheckPetAccessQuery(pet, joiner)).role()).isEqualTo("FAMILY");
		// 쓴 코드는 지우지 않는다. 만료 전에는 다른 회원도 같은 코드로 가족이 된다 (12/9 QA, #1046)
		assertThat(codeRows(pet)).isEqualTo(1);

		long second = uniqueMemberId();
		joinCall(second, code).andExpect(status().isOk());
		assertThat(memberships(pet, second)).isEqualTo(1);

		joinCall(joiner, code)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
		assertThat(memberships(pet, joiner)).isEqualTo(1);

		joinCall(uniqueMemberId(), " ").andExpect(status().isBadRequest());
	}

	@Test
	@DisplayName("#133-S4 없는 코드, 만료된 코드, 삭제된 반려동물의 코드는 404이고 가족이 생기지 않는다. 소유주와 가족은 409이고 다른 회원은 남은 코드로 가입한다")
	void unusableCodes() throws Exception {
		long owner = uniqueMemberId();
		long joiner = uniqueMemberId();
		long pet = pet(owner);
		String code = issue(owner, pet);

		joinCall(joiner, "ZZZZZZZZ")
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		// 만료 시각(발급 10분 뒤) 정각부터는 쓸 수 없다
		clock.setInstant(NOW.plus(Duration.ofMinutes(10)));
		joinCall(joiner, code)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));

		assertThat(memberships(pet, joiner)).isZero();

		clock.setInstant(NOW);
		// 배포 전에 24시간으로 만든 코드도 발급 10분 뒤에는 쓸 수 없다 (#1059 리뷰)
		String legacy = "HXQ7MPT3";
		Instant legacyIssuedAt = NOW.minus(Duration.ofMinutes(11));
		jdbc.update("insert into pet_invite_codes (pet_id, code_hash, issuer_member_id, expires_at, created_at)"
				+ " values (?, ?, ?, ?, ?)", pet, inviteCodes.hash(legacy), owner,
				Timestamp.from(legacyIssuedAt.plus(Duration.ofHours(24))), Timestamp.from(legacyIssuedAt));
		joinCall(joiner, legacy)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(memberships(pet, joiner)).isZero();
		long otherOwner = uniqueMemberId();
		long family = uniqueMemberId();
		long otherPet = pet(otherOwner);
		saveFamily.save(PetFamilyMember.join(otherPet, family, NOW));
		String validCode = issue(otherOwner, otherPet);

		joinCall(otherOwner, validCode)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
		joinCall(family, validCode)
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("CONFLICT"));
		assertThat(codeRows(otherPet)).isEqualTo(1);

		long newcomer = uniqueMemberId();
		joinCall(newcomer, validCode).andExpect(status().isOk());
		assertThat(memberships(otherPet, newcomer)).isEqualTo(1);

		long deletedPetOwner = uniqueMemberId();
		long deletedPetJoiner = uniqueMemberId();
		long deletedPet = pet(deletedPetOwner);
		String issuedCodeBody = issueCall(deletedPetOwner, deletedPet)
				.andExpect(status().isCreated())
				.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
		String deletedPetCode = JsonPath.read(issuedCodeBody, "$.code");

		mvc.perform(delete("/api/v1/pets/{petId}", deletedPet)
				.with(jwt().jwt(j -> j.subject("" + deletedPetOwner))))
				.andExpect(status().isNoContent());
		// #133-S22에서 프로필과 초대 코드를 같은 트랜잭션으로 정리한다.
		assertThat(codeRows(deletedPet)).isZero();

		joinCall(deletedPetJoiner, deletedPetCode)
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.code").value("NOT_FOUND"));
		assertThat(memberships(deletedPet, deletedPetJoiner)).isZero();
	}

	@Test
	@DisplayName("#133-S4 [동시성] 가입이 반려동물 잠금을 기다리는 사이 코드가 만료되면, 잠금 뒤 시각으로 판단해 404이고 코드는 만료된 채 남는다")
	void codeExpiresWhileWaitingForLock() throws Exception {
		long owner = uniqueMemberId();
		long joiner = uniqueMemberId();
		long pet = pet(owner);
		String code = issue(owner, pet);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try (var executor = Executors.newFixedThreadPool(2)) {
			// 다른 가족 변경 요청이 반려동물 행을 잡고 있는 상황
			Future<?> holder = executor.submit(() -> transaction.executeWithoutResult(status -> {
				lockPetOwners.lock(new LockPetOwnerQuery(pet));
				locked.countDown();
				awaitQuietly(release);
			}));
			assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();

			// 코드가 아직 유효할 때 가입을 시작한다. 코드는 읽었고, 반려동물 잠금에서 기다린다
			Future<?> joining = executor.submit(() -> join.join(new JoinFamilyCommand(joiner, code)));
			blockedOnPetsLock();

			// 기다리는 사이 만료 시각이 지나고, 그다음에 잠금이 풀린다
			clock.setInstant(NOW.plus(Duration.ofMinutes(10)).plusSeconds(1));
			release.countDown();
			holder.get(5, TimeUnit.SECONDS);

			assertThat(failureOf(joining)).isInstanceOf(InviteCodeNotFoundException.class);
		}
		assertThat(memberships(pet, joiner)).isZero();
		assertThat(codeRows(pet)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133-S5 [동시성] 두 회원이 같은 코드로 동시에 가입하면 둘 다 가족이 되고 코드는 남는다")
	void sameCodeAtOnce() throws Exception {
		long owner = uniqueMemberId();
		long pet = pet(owner);
		String code = issue(owner, pet);
		long d = uniqueMemberId();
		long e = uniqueMemberId();

		List<Throwable> failures = runTogether(
				() -> join.join(new JoinFamilyCommand(d, code)),
				() -> join.join(new JoinFamilyCommand(e, code)));

		// 코드를 지우지 않으므로 차례로 처리돼 둘 다 성공한다 (#1046)
		assertThat(failures).isEmpty();
		assertThat(memberships(pet, d)).isEqualTo(1);
		assertThat(memberships(pet, e)).isEqualTo(1);
		assertThat(codeRows(pet)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133-S19 같은 회원이 다른 코드 두 개로 동시에 가입하면 하나는 성공, 하나는 409이고, 두 코드는 남아 다른 회원이 쓸 수 있다")
	void sameMemberTwoCodesAtOnce() throws Exception {
		long owner = uniqueMemberId();
		long pet = pet(owner);
		String k1 = issue(owner, pet);
		String k2 = issue(owner, pet);
		long d = uniqueMemberId();

		List<Throwable> failures = runTogether(
				() -> join.join(new JoinFamilyCommand(d, k1)),
				() -> join.join(new JoinFamilyCommand(d, k2)));

		assertThat(failures).hasSize(1).first().isInstanceOf(AlreadyFamilyException.class);
		assertThat(memberships(pet, d)).isEqualTo(1);
		// 쓴 코드도 지우지 않는다 (#1046)
		assertThat(codeRows(pet)).isEqualTo(2);

		long other = uniqueMemberId();
		join.join(new JoinFamilyCommand(other, k1));
		join.join(new JoinFamilyCommand(uniqueMemberId(), k2));
		assertThat(memberships(pet, other)).isEqualTo(1);
		assertThat(codeRows(pet)).isEqualTo(2);
	}

	@Test
	@DisplayName("#133-S19 멤버십 저장이 실패하면 가입은 오류이고, 코드는 그대로 남아 다시 쓸 수 있다")
	void failedSaveRollsBackConsumedCode() {
		long owner = uniqueMemberId();
		long joiner = uniqueMemberId();
		long pet = pet(owner);
		String code = issue(owner, pet);
		// 첫 저장만 실패하고, 그다음부터는 진짜 저장소를 부른다
		// @Repository의 예외 번역이 감쌀 수 있으니, 종류가 아니라 우리가 던진 실패인지만 본다
		Mockito.doThrow(new RuntimeException("테스트용 저장 실패"))
				.doCallRealMethod()
				.when(saveFamily).save(any());

		assertThatThrownBy(() -> join.join(new JoinFamilyCommand(joiner, code)))
				.hasStackTraceContaining("테스트용 저장 실패");
		assertThat(codeRows(pet)).isEqualTo(1);
		assertThat(memberships(pet, joiner)).isZero();

		join.join(new JoinFamilyCommand(joiner, code));
		assertThat(memberships(pet, joiner)).isEqualTo(1);
		assertThat(codeRows(pet)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133 새 코드를 발급하면 같은 반려동물의 만료된 코드만 지우고, 아직 유효한 코드와 다른 반려동물의 코드는 남긴다. 거절된 발급은 정리하지 않는다")
	void issueDeletesExpiredCodesOfSamePet() throws Exception {
		long owner = uniqueMemberId();
		long pet = pet(owner);
		long otherOwner = uniqueMemberId();
		long otherPet = pet(otherOwner);
		issue(owner, pet);                    // NOW 발급 → NOW+10분 만료
		issue(otherOwner, otherPet);          // 다른 반려동물, 같이 만료됨
		clock.setInstant(NOW.plus(Duration.ofMinutes(5)));
		String stillValid = issue(owner, pet); // NOW+15분 만료

		// 첫 코드의 만료 시각 정각. 가입 기준(expires_at > now)으로는 이미 쓸 수 없는 코드다
		clock.setInstant(NOW.plus(Duration.ofMinutes(10)));
		// 권한이 없거나 없는 반려동물이면 거절만 하고 만료된 코드를 정리하지 않는다
		issueCall(uniqueMemberId(), pet).andExpect(status().isForbidden());
		issueCall(owner, Long.MAX_VALUE).andExpect(status().isNotFound());
		assertThat(codeRows(pet)).isEqualTo(2);
		issue(owner, pet);

		assertThat(codeRows(pet)).isEqualTo(2);
		assertThat(codeRows(otherPet)).isEqualTo(1);
		long joiner = uniqueMemberId();
		join.join(new JoinFamilyCommand(joiner, stillValid));
		assertThat(memberships(pet, joiner)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133-S18 [동시성] 가입이 잠금을 기다리는 사이 코드가 지워지고 같은 값이 다른 반려동물에 다시 발급되면 404이고, 새 코드와 두 반려동물의 멤버십은 그대로다")
	void sameValueReissuedToOtherPetWhileWaiting() throws Exception {
		long owner = uniqueMemberId();
		long otherOwner = uniqueMemberId();
		long joiner = uniqueMemberId();
		long pet = pet(owner);
		long otherPet = pet(otherOwner);
		String code = issue(owner, pet);
		String hash = inviteCodes.hash(code);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try (var executor = Executors.newFixedThreadPool(2)) {
			Future<?> holder = executor.submit(() -> transaction.executeWithoutResult(status -> {
				lockPetOwners.lock(new LockPetOwnerQuery(pet));
				locked.countDown();
				awaitQuietly(release);
			}));
			assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();

			// 가입은 코드(P의 행)를 읽은 뒤 P의 잠금에서 기다린다
			Future<?> joining = executor.submit(() -> join.join(new JoinFamilyCommand(joiner, code)));
			blockedOnPetsLock();

			// 기다리는 사이 원래 코드가 지워지고, 같은 해시가 다른 반려동물의 새 행으로 들어온다
			jdbc.update("delete from pet_invite_codes where code_hash = ?", hash);
			jdbc.update("insert into pet_invite_codes (pet_id, code_hash, issuer_member_id, expires_at, created_at)"
					+ " values (?, ?, ?, ?, ?)",
					otherPet, hash, otherOwner, Timestamp.from(NOW.plus(Duration.ofMinutes(10))), Timestamp.from(NOW));

			release.countDown();
			holder.get(5, TimeUnit.SECONDS);
			assertThat(failureOf(joining)).isInstanceOf(InviteCodeNotFoundException.class);
		}
		assertThat(memberships(pet, joiner)).isZero();
		assertThat(memberships(otherPet, joiner)).isZero();
		assertThat(codeRows(otherPet)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133-S22 [동시성] 프로필 삭제를 기다리던 가입은 폐기된 코드로 가족이 될 수 없다")
	void removalWinsOverJoinWaitingForPetLock() throws Exception {
		long owner = uniqueMemberId();
		long joiner = uniqueMemberId();
		long pet = pet(owner);
		String code = issue(owner, pet);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);

		try (var executor = Executors.newFixedThreadPool(2)) {
			Future<?> removing = executor.submit(() -> transaction.executeWithoutResult(status -> {
				lockPetOwners.lock(new LockPetOwnerQuery(pet));
				locked.countDown();
				awaitQuietly(release);
				deletePet.delete(new DeletePetCommand(owner, pet));
			}));
			assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
			Future<?> joining = executor.submit(() -> join.join(new JoinFamilyCommand(joiner, code)));
			try {
				blockedOnPetsLock();
			} finally {
				release.countDown();
			}
			removing.get(10, TimeUnit.SECONDS);
			assertThat(failureOf(joining)).isInstanceOf(InviteCodeNotFoundException.class);
		}
		assertThat(memberships(pet, joiner)).isZero();
		assertThat(codeRows(pet)).isZero();
	}

	private long pet(long owner) {
		return createPet.createReadyPet(owner, "보리", "DOG", null).petId();
	}

	private String issue(long member, long pet) {
		return issue.issue(new IssueInviteCodeCommand(member, pet)).code();
	}

	private ResultActions issueCall(long member, long pet) throws Exception {
		return mvc.perform(post("/api/v1/families/invite-codes")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"petId\":" + pet + "}")
				.with(jwt().jwt(j -> j.subject("" + member))));
	}

	private ResultActions joinCall(long member, String code) throws Exception {
		return mvc.perform(post("/api/v1/families/members")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"code\":\"" + code + "\"}")
				.with(jwt().jwt(j -> j.subject("" + member))));
	}

	private long codeRows(long pet) {
		return jdbc.queryForObject("select count(*) from pet_invite_codes where pet_id = ?", Long.class, pet);
	}

	private long memberships(long pet, long member) {
		return jdbc.queryForObject(
				"select count(*) from pet_family_members where pet_id = ? and member_id = ?", Long.class, pet, member);
	}

	// 두 작업을 같은 순간에 출발시키고, 실패한 쪽의 예외만 모아 돌려준다
	private List<Throwable> runTogether(Runnable first, Runnable second) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		List<Throwable> failures = new ArrayList<>();
		try (var executor = Executors.newFixedThreadPool(2)) {
			List<Future<?>> futures = new ArrayList<>();
			for (Runnable task : List.of(first, second)) {
				futures.add(executor.submit(() -> {
					awaitQuietly(start);
					task.run();
				}));
			}
			start.countDown();
			for (Future<?> future : futures) {
				Throwable failure = failureOf(future);
				if (failure != null) {
					failures.add(failure);
				}
			}
		}
		return failures;
	}

	// 성공했으면 null, 실패했으면 그 예외
	private static Throwable failureOf(Future<?> future) throws Exception {
		try {
			future.get(10, TimeUnit.SECONDS);
			return null;
		}
		catch (ExecutionException e) {
			return e.getCause();
		}
	}

	// PostgreSQL에서 다른 연결이 pets 행 잠금을 기다리고 있는지 본다 (FamilyAccessScenarioTest와 같은 방식)
	private void blockedOnPetsLock() {
		await().atMost(Duration.ofSeconds(8)).until(() -> jdbc.queryForObject(
				"select count(*) from pg_stat_activity where pid <> pg_backend_pid()"
						+ " and wait_event_type = 'Lock' and lower(query) like '%from pets%for %'",
				Long.class) > 0);
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException(e);
		}
	}

	// 회원 테이블과 외래 키가 없어, 겹치지 않는 아무 회원 id면 된다
	private long uniqueMemberId() {
		return ThreadLocalRandom.current().nextLong(1_000_000_000L, Long.MAX_VALUE / 2);
	}
}
