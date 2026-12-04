package com.pawmento.map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.map.application.exception.WalkAlreadyInProgressException;
import com.pawmento.map.application.port.in.AddWalkPointsCommand;
import com.pawmento.map.application.port.in.AddWalkPointsUseCase;
import com.pawmento.map.application.port.in.StartWalkCommand;
import com.pawmento.map.application.port.in.StartWalkUseCase;
import com.pawmento.map.application.port.in.EndWalkCommand;
import com.pawmento.map.application.port.in.EndWalkUseCase;
import com.pawmento.map.application.port.out.LockPetWalksPort;
import com.pawmento.map.application.port.out.SaveWalkPort;
import com.pawmento.map.domain.Walk;
import com.pawmento.map.domain.exception.WalkNotInProgressException;
import com.pawmento.member.application.exception.LocationConsentRequiredException;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.support.LocationConsents;
import com.pawmento.support.SignUpTokens;

import jakarta.servlet.http.Cookie;

// 산책 시작과 좌표 쌓기(활동 시각 갱신)가 중단 판정의 5분 경계에서 겹쳐도 같은 반려동물의 진행 중인 산책이 둘이 되지 않는지,
// 제어할 수 있는 시계와 래치로 순서를 고정해 확인한다. UseCase를 직접 불러 두 트랜잭션이 실제로 겹치게 한다.
// 위치정보 동의 철회와 산책 시작이 겹치는 경우(#506-S15)도 같은 감시 포트를 써서 여기서 확인한다.
// 산책 동의 확인 스위치를 켠 컨텍스트가 이 클래스 하나라, 동의 없을 때의 403 응답도 여기서 확인한다(컨텍스트를 늘리지 않으려고)
@Import({ TestcontainersConfiguration.class, WalkStartPointsRaceTest.ClockConfig.class })
@SpringBootTest(properties = { "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.map.walk-location-consent.enabled=true" })
@AutoConfigureMockMvc
class WalkStartPointsRaceTest {

	private static final Instant L = Instant.parse("2026-11-17T01:00:00Z");

	@TestConfiguration
	static class ClockConfig {

		@Bean
		@Primary
		TestClock raceClock() {
			return new TestClock();
		}

	}

	static final class TestClock extends Clock {

		private final AtomicReference<Instant> now = new AtomicReference<>(L);

		void set(Instant instant) {
			now.set(instant);
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.of("Asia/Seoul");
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now.get();
		}

	}

	@Autowired
	private TestClock clock;

	@Autowired
	private StartWalkUseCase startWalk;

	@Autowired
	private AddWalkPointsUseCase addPoints;

	@Autowired
	private CreatePetUseCase pets;

	@Autowired
	private JdbcTemplate jdbc;

	// 좌표를 쌓는 요청이 활동 시각을 저장한 직후(아직 커밋 전)에 멈추게 하려고 저장 포트를 감시한다
	@MockitoSpyBean
	private SaveWalkPort saveWalkPort;

	// 소유자 확인 뒤 반려동물 잠금을 잡기 직전에 멈추게 하려고 잠금 포트도 감시한다
	@MockitoSpyBean
	private LockPetWalksPort lockPetWalksPort;

	@Autowired
	private EndWalkUseCase endWalk;

	@Autowired
	private SignUpMemberUseCase members;

	@Autowired
	private SignUpTokens signUpTokens;

	@Autowired
	private LocationConsents locationConsents;

	@Autowired
	private RevokeLocationConsentUseCase revokeLocationConsent;

	@Autowired
	private MockMvc mockMvc;

	private long member;

	// 산책은 위치정보 동의를 확인하고(#506-S15), 확인하려면 회원 행이 있어야 한다. 테스트마다 동의한 회원을 새로 만든다
	@BeforeEach
	void signUpMemberWithLocationConsent() {
		member = members.signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", "산책 보호자"))
			.id();
		locationConsents.agree(member);
	}

	@Test
	@DisplayName("#73-S13 [동시성] 활동 시각을 갱신하는 좌표 요청이 커밋하기 전에 5분 경계를 넘어 새 산책을 시작해도, 같은 반려동물의 진행 중인 산책은 하나뿐이다")
	void startAtBoundaryWhileActivityUpdateIsUncommitted() throws Exception {
		long pet = pets.create(new CreatePetCommand(member, "콩이", "DOG", null)).petId();
		clock.set(L);
		long oldWalk = startWalk.start(new StartWalkCommand(member, pet)).walkId();

		CountDownLatch activitySaved = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		// 기존 산책(id가 있는 산책)의 저장만 멈춘다. 새 산책을 만드는 저장(id 없음)은 그대로 지나간다
		doAnswer(invocation -> {
			Object result = invocation.callRealMethod();
			activitySaved.countDown();
			assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
			return result;
		}).when(saveWalkPort).save(argThat((Walk walk) -> walk != null && walk.getId() != null));

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			// A: L+4분59.9초에 좌표를 받아 활동 시각을 L+4:59.9로 갱신하지만 커밋은 아직 하지 않는다
			clock.set(L.plusSeconds(299).plusMillis(900));
			Future<?> a = pool.submit(() -> addPoints.add(new AddWalkPointsCommand(member, oldWalk,
					List.of(new AddWalkPointsCommand.Point(37.5, 127.0, L.plusSeconds(299))))));
			assertThat(activitySaved.await(10, TimeUnit.SECONDS)).isTrue();

			// B: L+5분0.1초에 같은 반려동물의 새 산책을 시작한다. A의 커밋 전 값(L)만 보면 기존 산책이 중단된 것으로 보인다
			clock.set(L.plusSeconds(300).plusMillis(100));
			Future<?> b = pool.submit(() -> startWalk.start(new StartWalkCommand(member, pet)));
			waitUntilBlockedOnAdvisoryLockOrDone(b);

			release.countDown();
			a.get(15, TimeUnit.SECONDS);
			// A가 커밋한 뒤 B는 갱신된 활동 시각을 보고 이미 진행 중인 산책이 있다고 거절해야 한다
			assertThatThrownBy(() -> b.get(15, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
				.hasCauseInstanceOf(WalkAlreadyInProgressException.class);
		}
		finally {
			release.countDown();
			pool.shutdownNow();
			reset(saveWalkPort);
		}

		assertThat(activeWalkCount(pet, L.plusSeconds(300).plusMillis(200))).isEqualTo(1);
		assertThat(walkCount(pet)).isEqualTo(1);
	}

	@Test
	@DisplayName("#73-S2 [동시성] 좌표 요청이 소유자를 확인한 뒤 잠그기 전에 다른 요청이 산책을 끝내면, 좌표 요청은 409이고 끝낸 시각과 좌표가 그대로다")
	void walkEndedBetweenOwnerCheckAndLock() throws Exception {
		long pet = pets.create(new CreatePetCommand(member, "나비", "CAT", null)).petId();
		clock.set(L);
		long walk = startWalk.start(new StartWalkCommand(member, pet)).walkId();

		CountDownLatch ownerChecked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		// 소유자 확인 뒤 반려동물 잠금을 잡으려는 순간에 멈춘다. 이 시점에 산책을 읽어 두었다면 오래된 상태가 남는다
		doAnswer(invocation -> {
			ownerChecked.countDown();
			assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
			return invocation.callRealMethod();
		}).when(lockPetWalksPort).lock(pet);

		ExecutorService pool = Executors.newSingleThreadExecutor();
		try {
			clock.set(L.plusSeconds(30));
			Future<?> a = pool.submit(() -> addPoints.add(new AddWalkPointsCommand(member, walk,
					List.of(new AddWalkPointsCommand.Point(37.5, 127.0, L.plusSeconds(29))))));
			assertThat(ownerChecked.await(10, TimeUnit.SECONDS)).isTrue();

			// 다른 요청이 산책을 끝내고 커밋한다(끝내기는 반려동물 잠금을 잡지 않아 막히지 않는다)
			reset(lockPetWalksPort);
			endWalk.end(new EndWalkCommand(member, walk));
			Instant endedAt = jdbc.queryForObject("select ended_at from walks where id = ?", Timestamp.class, walk)
				.toInstant();
			release.countDown();

			assertThatThrownBy(() -> a.get(15, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
				.hasCauseInstanceOf(WalkNotInProgressException.class);
			// 오래된 상태로 저장했다면 끝낸 시각이 지워진다
			assertThat(jdbc.queryForObject("select ended_at from walks where id = ?", Timestamp.class, walk)
				.toInstant()).isEqualTo(endedAt);
			assertThat(jdbc.queryForObject("select count(*) from walk_points where walk_id = ?", Integer.class, walk))
				.isZero();
		}
		finally {
			release.countDown();
			pool.shutdownNow();
			reset(lockPetWalksPort);
		}
	}

	@Test
	@DisplayName("#73-S13 새 산책이 먼저 시작된 뒤에 온 좌표 요청은 중단된 이전 산책에 좌표를 쌓지 못하고 409다")
	void pointsAfterNewWalkStartedAreRejected() {
		long pet = pets.create(new CreatePetCommand(member, "보리", "DOG", null)).petId();
		clock.set(L);
		long oldWalk = startWalk.start(new StartWalkCommand(member, pet)).walkId();

		// 마지막 활동으로부터 5분이 지나 이전 산책은 중단이고, 새 산책을 시작한다
		clock.set(L.plusSeconds(300).plusMillis(100));
		startWalk.start(new StartWalkCommand(member, pet));
		clock.set(L.plusSeconds(300).plusMillis(300));

		assertThatThrownBy(() -> addPoints.add(new AddWalkPointsCommand(member, oldWalk,
				List.of(new AddWalkPointsCommand.Point(37.5, 127.0, L.plusSeconds(301))))))
			.isInstanceOf(WalkNotInProgressException.class);

		assertThat(activeWalkCount(pet, L.plusSeconds(300).plusMillis(400))).isEqualTo(1);
		assertThat(jdbc.queryForObject("select count(*) from walk_points where walk_id = ?", Integer.class, oldWalk))
			.isZero();
	}

	@Test
	@DisplayName("#506-S15 [동시성] 산책 시작이 위치정보 동의를 확인한 뒤 저장하기 전에 철회가 들어오면, 철회는 그 산책의 커밋을 기다리고 철회 뒤의 산책 시작은 403이다. 그 산책이 남긴 위치정보 확인자료는 철회가 지운다(#510-S8 [동시성])")
	void revokeWaitsForWalkStartedAfterConsentCheck() throws Exception {
		long pet = pets.create(new CreatePetCommand(member, "두부", "DOG", null)).petId();
		clock.set(L);

		CountDownLatch consentChecked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		AtomicReference<Integer> startPid = new AtomicReference<>();
		// 동의 확인을 통과하고 반려동물 잠금을 잡으려는 순간에 멈춘다. 아직 산책 행은 없다.
		// 산책 시작 트랜잭션 안에서 불리므로 같은 DB 세션의 번호(PID)를 읽어 둔다
		doAnswer(invocation -> {
			startPid.set(jdbc.queryForObject("select pg_backend_pid()", Integer.class));
			consentChecked.countDown();
			assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
			return invocation.callRealMethod();
		}).when(lockPetWalksPort).lock(pet);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<?> start = pool.submit(() -> startWalk.start(new StartWalkCommand(member, pet)));
			assertThat(consentChecked.await(10, TimeUnit.SECONDS)).isTrue();

			// 동의 확인이 회원 행을 잡고 있으므로 철회는 기다려야 한다. 잠금 없이 확인했다면 철회가 바로 커밋되고,
			// 그 뒤에 이전 동의로 산책이 저장된다
			Future<?> revoke = pool.submit(() -> revokeLocationConsent.revoke(member));
			assertThat(waitUntilBlockedBy(startPid.get())).as("산책 시작 세션 때문에 기다리는 철회 세션").isTrue();
			assertThat(revoke.isDone()).as("산책 시작이 커밋되기 전의 철회").isFalse();

			release.countDown();
			start.get(15, TimeUnit.SECONDS);
			revoke.get(15, TimeUnit.SECONDS);
		}
		finally {
			release.countDown();
			pool.shutdownNow();
			reset(lockPetWalksPort);
		}

		// 철회보다 먼저 커밋된 산책은 남는다. 그 파기는 #597의 전체 철회 작업이 맡는다
		assertThat(walkCount(pet)).as("철회 전에 커밋된 산책").isEqualTo(1);
		// 산책과 함께 커밋된 확인자료는 철회가 기다렸다가 지운다. 잠금 없이 기록했다면 철회 뒤에 한 줄이 남는다
		assertThat(usageCount(member)).as("철회 뒤 확인자료").isZero();
		assertThat(jdbc.queryForObject("select location_consent_version from member where id = ?", Integer.class,
				member)).as("철회 뒤 위치 동의 버전").isNull();
		// 철회가 커밋된 뒤에는 이전 동의로 새 산책을 저장하지 못한다
		assertThatThrownBy(() -> startWalk.start(new StartWalkCommand(member, pet)))
			.isInstanceOf(LocationConsentRequiredException.class);
		assertThat(walkCount(pet)).as("철회 뒤 산책").isEqualTo(1);
	}

	@Test
	@DisplayName("#506-S15 위치정보에 동의하지 않은 회원의 산책 시작과, 약관이 바뀌어 옛 버전이 된 회원의 좌표 보내기는 403 LOCATION_CONSENT_REQUIRED이고 저장되지 않는다. 거절된 요청은 위치정보 확인자료도 남기지 않는다(#510-S2)")
	void blockedWithoutCurrentConsent() throws Exception {
		clock.set(L);
		String email = UUID.randomUUID() + "@test.example";
		long without = members.signUp(signUpTokens.command(email, "Password123!", "동의 전 보호자")).id();
		Cookie cookie = login(email, "Password123!");
		long pet = pets.create(new CreatePetCommand(without, "보리", "DOG", null)).petId();

		mockMvc.perform(post("/api/v1/maps/walks").cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"petId\":" + pet + "}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("LOCATION_CONSENT_REQUIRED"));
		assertThat(walkCount(pet)).as("동의 전 산책").isZero();
		assertThat(usageCount(without)).as("동의 전 산책의 확인자료").isZero();

		// 동의해 산책을 시작한 뒤, 약관이 개정된 것처럼 동의한 버전을 지금 버전보다 낮춘다
		locationConsents.agree(without);
		long walk = startWalk.start(new StartWalkCommand(without, pet)).walkId();
		jdbc.update("update member set location_consent_version = 0 where id = ?", without);

		mockMvc.perform(post("/api/v1/maps/walks/" + walk + "/points").cookie(cookie)
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"points\":[{\"latitude\":37.5,\"longitude\":127.0,\"recordedAt\":\"" + L + "\"}]}"))
			.andExpect(status().isForbidden())
			.andExpect(jsonPath("$.code").value("LOCATION_CONSENT_REQUIRED"));
		assertThat(jdbc.queryForObject("select count(*) from walk_points where walk_id = ?", Integer.class, walk))
			.as("옛 버전 동의로 보낸 좌표").isZero();
		assertThat(usageCount(without)).as("동의하고 시작한 산책의 확인자료만").isEqualTo(1);
	}

	@Test
	@DisplayName("#510-S1 산책을 시작하고 같은 날 좌표를 세 번 보내도 위치정보 확인자료는 WALK_RECORD·DEVICE·OPERATOR 한 줄이고, 시각은 산책을 시작한 때다. 받은 회원 칸이 비어 있는 기록도 하루 한 줄로 묶인다")
	void walkUsageIsOneRowPerDay() {
		long pet = pets.create(new CreatePetCommand(member, "콩이", "DOG", null)).petId();
		clock.set(L);
		long walk = startWalk.start(new StartWalkCommand(member, pet)).walkId();
		for (int i = 1; i <= 3; i++) {
			clock.set(L.plusSeconds(i * 10L));
			addPoints.add(new AddWalkPointsCommand(member, walk,
					List.of(new AddWalkPointsCommand.Point(37.5, 127.0, L.plusSeconds(i * 10L - 1)))));
		}

		assertThat(jdbc.queryForList("""
				select purpose || ',' || source || ',' || recipient from location_usage_records
				where member_id = ? and recipient_member_id is null
				""", String.class, member)).as("확인자료").containsExactly("WALK_RECORD,DEVICE,OPERATOR");
		assertThat(jdbc.queryForObject("select used_at from location_usage_records where member_id = ?",
				Timestamp.class, member).toInstant()).as("그날 처음 쓴 시각").isEqualTo(L);
	}

	private Cookie login(String email, String password) throws Exception {
		Cookie cookie = mockMvc
			.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
			.andExpect(status().isOk())
			.andReturn()
			.getResponse()
			.getCookie(AccessTokenCookie.NAME);
		assertThat(cookie).isNotNull();
		return new Cookie(AccessTokenCookie.NAME, cookie.getValue());
	}

	// 산책 시작 세션(startPid) 때문에 잠금을 기다리는 다른 세션이 생길 때까지 5초 동안 본다.
	// 이 테스트에서 그 세션을 기다릴 수 있는 것은 철회뿐이다. 다른 테스트의 대기나 아직 시작하지 않은 철회로는 통과하지 않는다
	private boolean waitUntilBlockedBy(Integer startPid) throws InterruptedException {
		assertThat(startPid).as("산책 시작 세션 번호").isNotNull();
		long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
		while (System.nanoTime() < deadline) {
			Integer blocked = jdbc.queryForObject(
					"select count(*) from pg_stat_activity where ? = any(pg_blocking_pids(pid))", Integer.class,
					startPid);
			if (blocked != null && blocked > 0) {
				return true;
			}
			Thread.sleep(20);
		}
		return false;
	}

	// 잠금을 기다리는 쪽이 보이거나 B가 끝날 때까지 기다린다. 고치기 전에는 B가 기다리지 않고 바로 끝난다
	private void waitUntilBlockedOnAdvisoryLockOrDone(Future<?> b) throws InterruptedException {
		long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
		while (System.nanoTime() < deadline && !b.isDone()) {
			Integer waiting = jdbc.queryForObject(
					"select count(*) from pg_locks where locktype = 'advisory' and not granted", Integer.class);
			if (waiting != null && waiting > 0) {
				return;
			}
			Thread.sleep(20);
		}
	}

	// 기준 시각 기준으로 끝나지 않았고 마지막 활동이 5분 안인 산책의 수
	private int activeWalkCount(long petId, Instant at) {
		return jdbc.queryForObject(
				"select count(*) from walks where pet_id = ? and ended_at is null and last_activity_at >= ?",
				Integer.class, petId, Timestamp.from(at.minus(Walk.INTERRUPTED_AFTER)));
	}

	@Test
	@DisplayName("#510-S1 [경계] 하루 한 줄의 날짜는 한국 시간으로 자른다. 한국 자정 전(11/16 23:59)과 뒤(11/17 00:00)에 보낸 산책 기록은 UTC로는 같은 날이어도 두 줄이다")
	void walkUsageDayFollowsKoreanMidnight() {
		long pet = pets.create(new CreatePetCommand(member, "자정", "DOG", null)).petId();
		Instant beforeMidnight = Instant.parse("2026-11-16T14:59:30Z");
		clock.set(beforeMidnight);
		long walk = startWalk.start(new StartWalkCommand(member, pet)).walkId();
		clock.set(Instant.parse("2026-11-16T14:59:50Z"));
		addPoints.add(new AddWalkPointsCommand(member, walk,
				List.of(new AddWalkPointsCommand.Point(37.5, 127.0, Instant.parse("2026-11-16T14:59:45Z")))));
		clock.set(Instant.parse("2026-11-16T15:00:10Z"));
		addPoints.add(new AddWalkPointsCommand(member, walk,
				List.of(new AddWalkPointsCommand.Point(37.5, 127.0, Instant.parse("2026-11-16T15:00:05Z")))));

		assertThat(jdbc.queryForList("select used_on::text from location_usage_records where member_id = ? order by used_on",
				String.class, member)).as("한국 날짜별 확인자료").containsExactly("2026-11-16", "2026-11-17");
	}

	private int usageCount(long memberId) {
		return jdbc.queryForObject("select count(*) from location_usage_records where member_id = ?", Integer.class,
				memberId);
	}

	private int walkCount(long petId) {
		return jdbc.queryForObject("select count(*) from walks where pet_id = ?", Integer.class, petId);
	}

}
