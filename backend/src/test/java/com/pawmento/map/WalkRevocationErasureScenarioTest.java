package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;

import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.map.application.port.out.RequireLocationConsentPort;

import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.out.EraseRevokedWalksPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/diary/location-consent-revocation.md의 #597-S2·S4·S5에 있다. 위치 동의 전체 철회 작업(#775)의 산책 담당만 본다.
// 처리기가 부르는 member 출력 포트로 부르므로 map의 철회용 입력 포트까지 함께 확인한다. 작업 완료 판정은 DiaryPhotoMemberConsentScenarioTest가 본다.
// 산책 저장을 막는 동의 확인 스위치는 새 컨텍스트를 띄우지 않으려고 spy한 포트의 enabled()로 켠다
@PawmentoSpringTest
class WalkRevocationErasureScenarioTest {

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private SignUpMemberUseCase members;

	@Autowired
	private PetRegistrationPhotos pets;

	@Autowired
	private EraseRevokedWalksPort erasure;

	@Autowired
	private TransactionTemplate transaction;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@MockitoSpyBean
	private RequireLocationConsentPort consentGate;

	@BeforeEach
	void gateOn() {
		doReturn(true).when(consentGate).enabled();
	}

	@Test
	@DisplayName("#597-S2 철회한 회원이 자기 반려동물과 가족 반려동물에서 한 산책은 진행 중이어도 좌표·일시정지 구간·사진과 함께 없어지고, 같은 반려동물에서 다른 가족이 한 산책은 남는다. 다시 불러도 DONE이다 (#775)")
	void erasesWalksWrittenByRevokedMember() {
		long revoked = member();
		long family = member();
		long haru = pet(family, "하루");
		long own = pet(revoked, "보리");
		// 산책은 DB에 직접 넣으므로, 가족 가입 없이 다른 회원의 반려동물에 한 산책을 만들 수 있다
		long ended = walkWithPoints(haru, revoked, true);
		long inProgress = walkWithPoints(own, revoked, false);
		jdbcTemplate.update("""
				insert into walk_pause_intervals (walk_id, pause_index, paused_at, resumed_at)
				values (?, 0, now() - interval '2 minutes', now() - interval '1 minute')
				""", ended);
		jdbcTemplate.update("""
				insert into walk_activities (walk_id, client_id, kind, latitude, longitude, recorded_at, photo)
				values (?, ?, 'PHOTO', 37.5, 127.0, now(), ?)
				""", inProgress, UUID.randomUUID(), new byte[] {1, 2, 3});
		long kept = walkWithPoints(haru, family, true);

		assertThat(erasure.eraseWrittenBy(revoked, () -> true)).isEqualTo(LocationErasureProgress.DONE);

		assertThat(walkExists(ended)).as("가족 반려동물에서 끝낸 산책").isFalse();
		assertThat(walkExists(inProgress)).as("자기 반려동물에서 진행 중이던 산책").isFalse();
		assertThat(points(ended) + points(inProgress)).as("좌표").isZero();
		assertThat(count("walk_pause_intervals", ended)).as("일시정지 구간").isZero();
		assertThat(count("walk_activities", inProgress)).as("산책 사진").isZero();
		assertThat(walkExists(kept)).as("같은 반려동물에서 다른 가족이 한 산책").isTrue();
		assertThat(points(kept)).as("다른 가족의 좌표").isEqualTo(2);
		assertThat(erasure.eraseWrittenBy(revoked, () -> true)).as("다시 부름").isEqualTo(LocationErasureProgress.DONE);
	}

	@Test
	@DisplayName("#597-S4 산책 저장을 막는 동의 확인 스위치가 꺼져 있으면 철회한 회원의 산책은 지우지만 NOT_READY로 남겨 작업을 완료하지 않는다. 목록을 비운 뒤에도 새 산책이 저장될 수 있어서다 (#775 리뷰)")
	void holdsCompletionWhileWalkWritesAreNotBlocked() {
		doReturn(false).when(consentGate).enabled();
		long revoked = member();
		long walk = walkWithPoints(pet(revoked, "호두"), revoked, false);

		assertThat(erasure.eraseWrittenBy(revoked, () -> true)).isEqualTo(LocationErasureProgress.NOT_READY);

		assertThat(walkExists(walk)).as("지운 산책").isFalse();
		assertThat(points(walk)).as("좌표").isZero();
	}

	@Test
	@DisplayName("#597-S5 철회 작업이 이미 끝났으면(다른 처리기가 먼저 완료하고 재동의) 산책을 더 지우지 않고 PENDING이다. 그사이 새로 한 산책은 남는다 (#775)")
	void keepsWalksWhenJobIsNoLongerProcessing() {
		long revoked = member();
		long walk = walkWithPoints(pet(revoked, "콩이"), revoked, true);

		assertThat(erasure.eraseWrittenBy(revoked, () -> false)).isEqualTo(LocationErasureProgress.PENDING);

		assertThat(walkExists(walk)).as("재동의 뒤의 산책").isTrue();
		assertThat(points(walk)).as("좌표").isEqualTo(2);
	}

	@Test
	@DisplayName("#597-S4 [동시성] 진행 중인 산책에 좌표 저장이 산책 행을 잠근 채 좌표를 넣는 중이면, 철회 파기는 그 저장이 끝나기를 기다렸다가 새 좌표까지 지운다 (#775)")
	void waitsForPointsInFlight() throws Exception {
		long revoked = member();
		long walk = walkWithPoints(pet(revoked, "구름"), revoked, false);
		CountDownLatch locked = new CountDownLatch(1);
		ExecutorService executor = Executors.newSingleThreadExecutor();
		LocationErasureProgress progress;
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

			progress = erasure.eraseWrittenBy(revoked, () -> true);
			adding.get(5, TimeUnit.SECONDS);
		}
		finally {
			executor.shutdownNow();
		}

		assertThat(progress).isEqualTo(LocationErasureProgress.DONE);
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
		return count("walk_points", walkId);
	}

	private long count(String table, long walkId) {
		return jdbcTemplate.queryForObject("select count(*) from " + table + " where walk_id = ?", Long.class, walkId);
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
