package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.map.application.port.in.PurgeWalksUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S33, #511)에 있다.
// map이 맡는 산책·좌표 삭제만 확인한다. 다이어리 위치(지도 핀)는 diary의 삭제가 지운다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다
@PawmentoSpringTest
class WalkPurgeScenarioTest {

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SignUpMemberUseCase members;

	@Autowired
	private PetRegistrationPhotos pets;

	@Autowired
	private PurgeWalksUseCase purge;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("#155-S33 작성자 기준으로 지우면 그 회원이 가족 반려동물과 자기 반려동물에서 한 산책과 좌표가 모두 없어지고, 같은 반려동물에서 다른 가족이 한 산책은 그대로다")
	void deleteWrittenBy() {
		long writer = member();
		long other = member();
		long haru = pet(other, "하루");
		long own = pet(writer, "보리");
		// 산책은 DB에 직접 넣으므로, 가족 가입 없이 다른 회원의 반려동물에 한 산책을 만들 수 있다
		long ended = walkWithPoints(haru, writer, true);
		long inProgress = walkWithPoints(own, writer, false);
		jdbcTemplate.update("""
				insert into walk_pause_intervals (walk_id, pause_index, paused_at, resumed_at)
				values (?, 0, now() - interval '2 minutes', now() - interval '1 minute')
				""", ended);
		long kept = walkWithPoints(haru, other, true);

		transaction.executeWithoutResult(status -> purge.deleteWrittenBy(writer));

		assertThat(walkExists(ended)).as("가족 반려동물에서 끝낸 산책").isFalse();
		assertThat(walkExists(inProgress)).as("자기 반려동물에서 진행 중이던 산책").isFalse();
		assertThat(points(ended) + points(inProgress)).as("좌표").isZero();
		assertThat(walkExists(kept)).as("같은 반려동물에서 다른 가족이 한 산책").isTrue();
		assertThat(points(kept)).as("다른 회원의 좌표").isEqualTo(2);
	}

	@Test
	@DisplayName("#155-S33 반려동물 기준으로 지우면 그 반려동물의 산책과 좌표가 작성자와 상관없이 모두 없어지고, 다른 반려동물은 그대로다. 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
	void deleteOfPet() {
		long owner = member();
		long formerFamily = member();
		long target = pet(owner, "콩이");
		long ownerWalk = walkWithPoints(target, owner, true);
		long familyWalk = walkWithPoints(target, formerFamily, true);
		jdbcTemplate.update("""
				insert into walk_pause_intervals (walk_id, pause_index, paused_at, resumed_at)
				values (?, 0, now() - interval '2 minutes', now() - interval '1 minute')
				""", ownerWalk);
		long kept = walkWithPoints(pet(owner, "보리"), owner, true);

		assertThatThrownBy(() -> purge.deleteOfPet(target)).as("트랜잭션 밖")
			.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(walkExists(ownerWalk)).isTrue();

		transaction.executeWithoutResult(status -> purge.deleteOfPet(target));

		assertThat(walkExists(ownerWalk)).as("소유자의 산책").isFalse();
		assertThat(walkExists(familyWalk)).as("예전 가족의 산책").isFalse();
		assertThat(points(ownerWalk) + points(familyWalk)).as("좌표").isZero();
		assertThat(walkExists(kept)).as("다른 반려동물의 산책").isTrue();
	}

	@Test
	@DisplayName("#155-S33 [동시성] 이미 인증을 통과한 좌표 저장이 산책 행을 잠근 채 좌표를 넣는 중이면, 하드 삭제는 그 저장이 끝나기를 기다렸다가 새 좌표까지 지운다")
	void waitsForPointsInFlight() throws Exception {
		long writer = member();
		long walk = walkWithPoints(pet(writer, "보리"), writer, false);
		CountDownLatch locked = new CountDownLatch(1);
		ExecutorService executor = Executors.newSingleThreadExecutor();
		try {
			// AddWalkPointsService처럼 산책 행을 잠그고, 잠깐 뒤 좌표를 넣고 커밋한다
			Future<?> adding = executor.submit(() -> transaction.executeWithoutResult(status -> {
				jdbcTemplate.queryForObject("select id from walks where id = ? for update", Long.class, walk);
				locked.countDown();
				sleepQuietly(500);
				jdbcTemplate.update("""
						insert into walk_points (walk_id, latitude, longitude, recorded_at)
						values (?, 37.7, 127.2, now())
						""", walk);
			}));
			assertThat(locked.await(5, TimeUnit.SECONDS)).as("좌표 저장이 산책 행을 잠금").isTrue();

			transaction.executeWithoutResult(status -> purge.deleteWrittenBy(writer));
			adding.get(5, TimeUnit.SECONDS);
		}
		finally {
			executor.shutdownNow();
		}

		assertThat(walkExists(walk)).as("산책").isFalse();
		assertThat(points(walk)).as("저장 중이던 좌표까지").isZero();
	}

	private long member() {
		return members.signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", "산책 보호자"))
			.id();
	}

	private long pet(long owner, String name) {
		return pets.createReadyPet(owner, name, "DOG", null).petId();
	}

	// 산책 하나와 좌표 2개를 DB에 직접 넣는다. ended가 false면 진행 중인 산책이다
	private long walkWithPoints(long petId, long memberId, boolean ended) {
		long walkId = jdbcTemplate.queryForObject("""
				insert into walks (pet_id, created_by, started_at, ended_at, last_activity_at, created_at, updated_at)
				values (?, ?, now() - interval '1 hour', %s, now(), now(), now()) returning id
				""".formatted(ended ? "now() - interval '30 minutes'" : "null"), Long.class, petId, memberId);
		jdbcTemplate.update("""
				insert into walk_points (walk_id, latitude, longitude, recorded_at)
				values (?, 37.5, 127.0, now() - interval '50 minutes'), (?, 37.6, 127.1, now() - interval '40 minutes')
				""", walkId, walkId);
		return walkId;
	}

	private boolean walkExists(long walkId) {
		return jdbcTemplate.queryForObject("select count(*) from walks where id = ?", Long.class, walkId) > 0;
	}

	private long points(long walkId) {
		return jdbcTemplate.queryForObject("select count(*) from walk_points where walk_id = ?", Long.class, walkId);
	}

	private static void sleepQuietly(long millis) {
		try {
			Thread.sleep(millis);
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

}
