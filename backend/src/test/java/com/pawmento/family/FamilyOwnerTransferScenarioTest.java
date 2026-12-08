package com.pawmento.family;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;

import com.pawmento.family.application.exception.AlreadyFamilyException;
import com.pawmento.family.application.exception.FamilyAccessDeniedException;
import com.pawmento.family.application.exception.InvalidPetHandOverException;
import com.pawmento.family.application.port.in.IssueInviteCodeCommand;
import com.pawmento.family.application.port.in.IssueInviteCodeUseCase;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.in.JoinFamilyUseCase;
import com.pawmento.family.application.port.in.TransferPetOwnerCommand;
import com.pawmento.family.application.port.in.TransferPetOwnerUseCase;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;

// 시나리오는 docs/family/membership.md의 #133-S13·S14·S16·S17·S20·S26이다. 실제 PostgreSQL로 HTTP·잠금 순서를 확인한다
// S15(넘겨받는 쪽에 같은 태그)는 pet 포트의 동작이라 PetOwnerTransferScenarioTest가 맡는다
// 테스트 메서드에는 트랜잭션을 두지 않는다. 각 요청이 실제처럼 따로 커밋해야 롤백과 잠금 대기를 볼 수 있다
@PawmentoSpringTest
@AutoConfigureMockMvc
class FamilyOwnerTransferScenarioTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private PetRegistrationPhotos createPet;

	@Autowired
	private TransferPetOwnerUseCase transfer;

	@Autowired
	private IssueInviteCodeUseCase issue;

	@Autowired
	private JoinFamilyUseCase join;

	@Autowired
	private PlatformTransactionManager transactionManager;

	// 가족 저장소 어댑터 하나가 조회·저장·삭제 포트를 함께 구현한다(공통 spy). 평소엔 진짜를 부르고, 장애·동시성 테스트에서만 끼어든다
	@Autowired
	private LoadPetFamilyMemberPort families;

	@Test
	@DisplayName("#133-S13 소유주가 가족에게 넘기면 200이고 B가 소유주, A가 가족이 된다. 이후 모드 변경은 B만 할 수 있다")
	void ownerTransfersToFamily() throws Exception {
		long owner = uniqueMemberId();
		long family = uniqueMemberId();
		long pet = pet(owner);
		saveFamily(pet, family);

		transferCall(owner, pet, family).andExpect(status().isOk());

		assertThat(ownerOf(pet)).isEqualTo(family);
		assertThat(memberships(pet, family)).isZero();
		assertThat(memberships(pet, owner)).isEqualTo(1);
		modeCall(family, pet).andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("GARDEN"));
		modeCall(owner, pet).andExpect(status().isForbidden());
	}

	@Test
	@DisplayName("#133-S14 가족이 아닌 회원이나 자신을 고르면 400, 가족의 요청은 대상 멤버십을 지우기 전에 403이고 소유주는 그대로다")
	void transferRefusals() throws Exception {
		long owner = uniqueMemberId();
		long first = uniqueMemberId();
		long second = uniqueMemberId();
		long outsider = uniqueMemberId();
		long pet = pet(owner);
		saveFamily(pet, first);
		saveFamily(pet, second);

		transferCall(owner, pet, outsider)
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"));
		transferCall(owner, pet, owner).andExpect(status().isBadRequest());
		mvc.perform(post("/api/v1/families/owner-transfers").with(login(owner))
				.contentType(MediaType.APPLICATION_JSON).content("{\"petId\":" + pet + "}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("VALIDATION"));

		transferCall(first, pet, second)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("FORBIDDEN"));
		Mockito.verify((DeletePetFamilyMemberPort) families, never()).delete(eq(pet), eq(second));
		transferCall(owner, Long.MAX_VALUE, first).andExpect(status().isNotFound());

		assertThat(ownerOf(pet)).isEqualTo(owner);
		assertThat(memberships(pet, owner)).isZero();
		assertThat(memberships(pet, first)).isEqualTo(1);
		assertThat(memberships(pet, second)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133-S16 [장애] 소유주를 바꾼 뒤 이전 소유주의 가족 저장이 실패하면 전부 롤백되어 A가 소유주, B가 가족으로 남는다")
	void failedFormerOwnerSaveRollsBackAll() {
		long owner = uniqueMemberId();
		long family = uniqueMemberId();
		long pet = pet(owner);
		saveFamily(pet, family);
		Mockito.doThrow(new RuntimeException("테스트용 가족 저장 실패"))
				.when((SavePetFamilyMemberPort) families)
				.save(argThat(m -> m != null && m.getPetId().equals(pet) && m.getMemberId().equals(owner)));

		assertThatThrownBy(() -> transfer.transfer(new TransferPetOwnerCommand(owner, pet, family)))
				.hasStackTraceContaining("테스트용 가족 저장 실패");

		// 테스트 메서드에는 트랜잭션이 없어, 아래 조회는 이전과 다른 연결에서 커밋된 상태를 읽는다
		assertThat(ownerOf(pet)).isEqualTo(owner);
		assertThat(memberships(pet, family)).isEqualTo(1);
		assertThat(memberships(pet, owner)).isZero();
	}

	@Test
	@DisplayName("#133-S17 [동시성] B로의 이전이 잠금을 쥔 사이 C로의 이전이 오면 기다렸다가 A가 소유주가 아니어서 403이다")
	void concurrentTransfersToDifferentMembers() throws Exception {
		long owner = uniqueMemberId();
		long first = uniqueMemberId();
		long second = uniqueMemberId();
		long pet = pet(owner);
		saveFamily(pet, first);
		saveFamily(pet, second);
		CountDownLatch deleted = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		// B로의 이전이 반려동물을 잠그고 B의 멤버십을 지운 바로 그 순간 멈춘다
		pauseAfterDelete(pet, first, deleted, release);

		try (var executor = Executors.newFixedThreadPool(2)) {
			Future<?> toFirst = executor.submit(() -> transfer.transfer(new TransferPetOwnerCommand(owner, pet, first)));
			assertThat(deleted.await(5, TimeUnit.SECONDS)).isTrue();

			Future<?> toSecond = executor.submit(() -> transfer.transfer(new TransferPetOwnerCommand(owner, pet, second)));
			blockedOnPetsLock();
			assertThat(toSecond.isDone()).isFalse();

			release.countDown();
			toFirst.get(10, TimeUnit.SECONDS);
			assertThat(failureOf(toSecond)).isInstanceOf(FamilyAccessDeniedException.class);
		}
		assertThat(ownerOf(pet)).isEqualTo(first);
		assertThat(memberships(pet, first)).isZero();
		assertThat(memberships(pet, second)).isEqualTo(1);
		assertThat(memberships(pet, owner)).isEqualTo(1);
	}

	@Test
	@DisplayName("#133-S20 [동시성] B에게 넘기는 이전이 잠금을 쥔 사이 B가 코드로 가입하면, 기다렸다가 B가 소유주라 409이고 코드는 남는다")
	void joinWhileTransferHoldsLock() throws Exception {
		long owner = uniqueMemberId();
		long family = uniqueMemberId();
		long pet = pet(owner);
		saveFamily(pet, family);
		String code = issue.issue(new IssueInviteCodeCommand(owner, pet)).code();
		CountDownLatch deleted = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		pauseAfterDelete(pet, family, deleted, release);

		try (var executor = Executors.newFixedThreadPool(2)) {
			Future<?> transferring = executor.submit(() -> transfer.transfer(new TransferPetOwnerCommand(owner, pet, family)));
			assertThat(deleted.await(5, TimeUnit.SECONDS)).isTrue();

			// 코드는 커밋된 상태로 남아 있어, 가입은 코드를 읽은 뒤 반려동물 잠금에서 기다린다
			Future<?> joining = executor.submit(() -> join.join(new JoinFamilyCommand(family, code)));
			blockedOnPetsLock();
			assertThat(joining.isDone()).isFalse();

			release.countDown();
			transferring.get(10, TimeUnit.SECONDS);
			assertThat(failureOf(joining)).isInstanceOf(AlreadyFamilyException.class);
		}
		assertThat(ownerOf(pet)).isEqualTo(family);
		assertThat(memberships(pet, family)).isZero();
		assertThat(codesBy(pet, owner)).isEqualTo(1);
		assertThat(jdbc.queryForObject(
				"select count(*) from pet_family_members m join pets p on p.id = m.pet_id"
						+ " where m.pet_id = ? and m.member_id = p.owner_member_id",
				Long.class, pet)).isZero();
	}

	@Test
	@DisplayName("#133-S26 [동시성] 받는 회원의 탈퇴가 회원 행을 잠근 사이 온 이전은 탈퇴 커밋을 기다렸다가 400이고 소유주는 그대로다")
	void transferWaitsForRecipientWithdrawal() throws Exception {
		long owner = member();
		long family = member();
		long pet = pet(owner);
		saveFamily(pet, family);

		assertThat(failureWhileWithdrawing(family, owner, pet, family)).isInstanceOf(InvalidPetHandOverException.class);

		assertThat(ownerOf(pet)).isEqualTo(owner);
		assertThat(memberships(pet, family)).isEqualTo(1);
		assertThat(memberships(pet, owner)).isZero();
	}

	@Test
	@DisplayName("#133-S26 [동시성] 요청한 소유주의 탈퇴가 회원 행을 잠근 사이 온 이전은 기다렸다가 403이고, 탈퇴한 소유주가 가족으로 남지 않는다")
	void transferWaitsForRequesterWithdrawal() throws Exception {
		long owner = member();
		long family = member();
		long pet = pet(owner);
		saveFamily(pet, family);

		assertThat(failureWhileWithdrawing(owner, owner, pet, family)).isInstanceOf(FamilyAccessDeniedException.class);

		assertThat(ownerOf(pet)).isEqualTo(owner);
		assertThat(memberships(pet, owner)).isZero();
		assertThat(memberships(pet, family)).isEqualTo(1);
	}

	// 탈퇴가 회원 행을 잠그고 탈퇴 대기로 바꾼 뒤 아직 커밋하지 않은 상태에서 이전을 보낸다 (WithdrawalScenarioTest #155-S21과 같은 방식).
	// 이전이 그 회원 행에서 기다리는 것을 확인한 뒤 탈퇴를 커밋하고, 이전의 실패를 돌려준다
	private Throwable failureWhileWithdrawing(long withdrawing, long requester, long pet, long target) throws Exception {
		TransactionStatus withdrawal = transactionManager.getTransaction(TransactionDefinition.withDefaults());
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			jdbc.update("update member set status = 'WITHDRAWN', withdrawn_at = now(), auth_version = auth_version + 1"
					+ " where id = ?", withdrawing);
			Future<?> transferring = executor.submit(
					() -> transfer.transfer(new TransferPetOwnerCommand(requester, pet, target)));
			blockedOnMemberLock();
			assertThat(transferring.isDone()).isFalse();

			transactionManager.commit(withdrawal);
			return failureOf(transferring);
		}
		finally {
			if (!withdrawal.isCompleted()) {
				transactionManager.rollback(withdrawal);
			}
			executor.shutdownNow();
		}
	}

	// 회원 행 잠금을 보려면 실제 회원 행이 있어야 한다. 다른 테스트는 회원 행 없이 아무 id를 쓴다
	private long member() {
		long id = uniqueMemberId();
		jdbc.update("insert into member(id,email,nickname,tag,role,created_at) values(?,?,?,?,'USER',now())",
				id, "transfer-" + id + "@test.example", "이전 가족", String.format("%04d", id % 10000));
		return id;
	}

	// PostgreSQL에서 다른 연결이 회원 행 잠금(for share)을 기다리고 있는지 본다
	private void blockedOnMemberLock() {
		await().atMost(Duration.ofSeconds(8)).until(() -> jdbc.queryForObject(
				"select count(*) from pg_stat_activity where pid <> pg_backend_pid()"
						+ " and wait_event_type = 'Lock' and lower(query) like '%from member %for share%'",
				Long.class) > 0);
	}

	private void pauseAfterDelete(long pet, long member, CountDownLatch deleted, CountDownLatch release) {
		Mockito.doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			deleted.countDown();
			awaitQuietly(release);
			return result;
		}).when((DeletePetFamilyMemberPort) families).delete(eq(pet), eq(member));
	}

	private long pet(long owner) {
		return createPet.createReadyPet(owner, "보리", "DOG", null).petId();
	}

	private void saveFamily(long pet, long member) {
		((SavePetFamilyMemberPort) families).save(PetFamilyMember.join(pet, member, Instant.now()));
	}

	private RequestPostProcessor login(long member) {
		return jwt().jwt(j -> j.subject("" + member));
	}

	private ResultActions transferCall(long requester, long pet, long target) throws Exception {
		return mvc.perform(post("/api/v1/families/owner-transfers").with(login(requester))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"petId\":" + pet + ",\"memberId\":" + target + "}"));
	}

	private ResultActions modeCall(long member, long pet) throws Exception {
		return mvc.perform(patch("/api/v1/pets/" + pet + "/mode").with(login(member))
				.contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"GARDEN\"}"));
	}

	private long ownerOf(long pet) {
		return jdbc.queryForObject("select owner_member_id from pets where id = ?", Long.class, pet);
	}

	private long memberships(long pet, long member) {
		return jdbc.queryForObject(
				"select count(*) from pet_family_members where pet_id = ? and member_id = ?", Long.class, pet, member);
	}

	private long codesBy(long pet, long issuer) {
		return jdbc.queryForObject(
				"select count(*) from pet_invite_codes where pet_id = ? and issuer_member_id = ?", Long.class, pet, issuer);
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

	// PostgreSQL에서 다른 연결이 pets 행 잠금을 기다리고 있는지 본다 (FamilyLeaveScenarioTest와 같은 방식)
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
