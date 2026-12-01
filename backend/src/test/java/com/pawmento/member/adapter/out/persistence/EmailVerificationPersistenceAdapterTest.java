package com.pawmento.member.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.ZoneId;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.awaitility.Awaitility;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.exception.EmailVerificationConflictException;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.VerificationPurpose;

// 시나리오는 docs/member/email-verification.md에 있다. 저장 모양, 이메일·용도 유일 제약, 다시 받기·지우기의 조건을
// 진짜 PostgreSQL로 확인한다. 어댑터가 문장마다 트랜잭션을 열기 때문에 테스트에는 트랜잭션을 두지 않고, 끝나면 직접 지운다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
class EmailVerificationPersistenceAdapterTest {

	// DB는 마이크로초까지 저장하므로 비교하기 쉽게 초 단위로 둔다
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private static final Instant SENT_AT = Instant.parse("2026-11-26T09:00:00Z");

	private final String email = "verify-" + UUID.randomUUID() + "@test.com";

	@Autowired
	private EmailVerificationPersistenceAdapter adapter;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private TransactionTemplate transaction;

	@AfterEach
	void cleanUp() {
		jdbcTemplate.update("delete from email_verification where email = ?", email);
	}

	private EmailVerification sent(String codeHash, Instant sentAt) {
		return EmailVerification.send(email, VerificationPurpose.SIGNUP, codeHash, sentAt, LocalDate.ofInstant(sentAt, SEOUL));
	}

	@Test
	@DisplayName("#279-S3 [동시성] 같은 이메일·용도를 또 저장하면 409 예외이고, 용도가 다르면 따로 저장된다")
	void duplicateEmailAndPurposeConflicts() {
		adapter.save(sent("hash-1", SENT_AT));

		assertThatThrownBy(() -> adapter.save(sent("hash-2", SENT_AT)))
				.isInstanceOf(EmailVerificationConflictException.class);
		adapter.save(EmailVerification.send(email, VerificationPurpose.PASSWORD_RESET, "hash-3", SENT_AT, LocalDate.ofInstant(SENT_AT, SEOUL)));

		assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getCodeHash()).isEqualTo("hash-1");
		assertThat(jdbcTemplate.queryForObject("select count(*) from email_verification where email = ?",
				Integer.class, email)).isEqualTo(2);
	}

	@Test
	@DisplayName("#279-S3 [동시성] 다시 받기가 동시에 와도 한 번만 바뀌고, 저장된 해시와 같은 번호는 기존 발송을 보존한다")
	void concurrentResendChangesOnce() throws Exception {
		adapter.save(sent("hash-0", SENT_AT));
		Instant now = SENT_AT.plus(EmailVerification.RESEND_AFTER);
		int requests = 8;
		ExecutorService pool = Executors.newFixedThreadPool(requests);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int i = 0; i < requests; i++) {
				String codeHash = "hash-" + (i + 1);
				results.add(pool.submit(() -> {
					start.await();
					return adapter.resend(sent(codeHash, now), now.minus(EmailVerification.RESEND_AFTER));
				}));
			}
			start.countDown();

			int changed = 0;
			for (Future<Boolean> result : results) {
				if (result.get(30, TimeUnit.SECONDS)) {
					changed++;
				}
			}
			assertThat(changed).isEqualTo(1);
		}
		finally {
			pool.shutdownNow();
		}
		assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getCodeHash())
				.isNotEqualTo("hash-0").startsWith("hash-");

		cleanUp();

		EmailVerification first = adapter.save(sent("hash-1", SENT_AT));
		// 60초는 지났지만 새 번호의 해시가 저장된 해시와 같다 (서비스가 읽은 뒤 다른 요청이 같은 번호로 바꾼 경우)
		assertThat(adapter.resend(sent("hash-1", now), SENT_AT)).as("기존 번호 해시=%s", "hash-1").isFalse();

		EmailVerification kept = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		assertThat(kept.getSendId()).isEqualTo(first.getSendId());
		assertThat(kept.getSentAt()).isEqualTo(SENT_AT);
		assertThat(kept.getCodeExpiresAt()).isEqualTo(first.getCodeExpiresAt());
	}

	@Test
	@DisplayName("#279-S4 [동시성] 다른 요청이 다시 받기로 바꾼 뒤라면, 앞 발송의 풀어 주기는 새 발송을 건드리지 않는다")
	void releaseDoesNotTouchNewerSend() {
		EmailVerification first = adapter.save(sent("hash-1", SENT_AT));
		Instant now = SENT_AT.plus(EmailVerification.RESEND_AFTER);
		EmailVerification second = sent("hash-2", now);
		assertThat(adapter.resend(second, SENT_AT)).isTrue();

		assertThat(adapter.release(first.getId(), first.getSendId(), now)).isFalse();
		EmailVerification remaining = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		assertThat(remaining.getSendId()).isEqualTo(second.getSendId());
		assertThat(remaining.getCodeHash()).isEqualTo("hash-2");
	}

	@Test
	@DisplayName("#279-S3 [보안] 확인한 뒤 다시 받으면 DB에서도 확인 시각과 토큰이 지워진다")
	void resendClearsStoredConfirmation() {
		adapter.save(sent("hash-1", SENT_AT));
		jdbcTemplate.update("""
				update email_verification set verified_at = ?, token_hash = 'token-hash', token_expires_at = ?
				where email = ?
				""", java.sql.Timestamp.from(SENT_AT.plusSeconds(10)),
				java.sql.Timestamp.from(SENT_AT.plus(EmailVerification.TOKEN_VALID_FOR)), email);
		Instant now = SENT_AT.plus(EmailVerification.RESEND_AFTER);

		assertThat(adapter.resend(sent("hash-2", now), SENT_AT)).isTrue();

		EmailVerification resent = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		assertThat(resent.getCodeHash()).isEqualTo("hash-2");
		assertThat(resent.getVerifiedAt()).isNull();
		assertThat(resent.getTokenHash()).isNull();
		assertThat(resent.getTokenExpiresAt()).isNull();
	}

	private int failedAttempts() {
		return jdbcTemplate.queryForObject("select failed_attempts from email_verification where email = ?",
				Integer.class, email);
	}

	@Test
	@DisplayName("#279-S6 [동시성] 같은 발송의 순차·동시 실패를 다섯 번까지만 세고 확인 저장도 거절한다")
	void concurrentFailuresStopAtFive() throws Exception {
		{
			EmailVerification saved = adapter.save(sent("hash-1", SENT_AT));

			assertThat(adapter.recordFailure(saved.getId(), "other-send")).isFalse();
			assertThat(failedAttempts()).isZero();

			for (int i = 0; i < EmailVerification.MAX_FAILED_ATTEMPTS; i++) {
				assertThat(adapter.recordFailure(saved.getId(), saved.getSendId())).as("순차 실패 번호=%s", i + 1).isTrue();
			}
			assertThat(adapter.recordFailure(saved.getId(), saved.getSendId())).isFalse();
			assertThat(failedAttempts()).isEqualTo(EmailVerification.MAX_FAILED_ATTEMPTS);
		}

		cleanUp();

		{
			EmailVerification saved = adapter.save(sent("hash-1", SENT_AT));
			int requests = 10;
			ExecutorService pool = Executors.newFixedThreadPool(requests);
			CountDownLatch start = new CountDownLatch(1);
			try {
				List<Future<Boolean>> results = new ArrayList<>();
				for (int i = 0; i < requests; i++) {
					results.add(pool.submit(() -> {
						start.await();
						return adapter.recordFailure(saved.getId(), saved.getSendId());
					}));
				}
				start.countDown();

				int counted = 0;
				for (Future<Boolean> result : results) {
					if (result.get(30, TimeUnit.SECONDS)) {
						counted++;
					}
				}
				assertThat(counted).isEqualTo(EmailVerification.MAX_FAILED_ATTEMPTS);
			}
			finally {
				pool.shutdownNow();
			}
			assertThat(failedAttempts()).isEqualTo(EmailVerification.MAX_FAILED_ATTEMPTS);
		}

		cleanUp();

		{
			Instant sentAt = now();
			EmailVerification saved = adapter.save(sent("hash-1", sentAt));
			EmailVerification confirmed = saved.confirm("token-hash", sentAt.plusSeconds(1));
			for (int i = 0; i < EmailVerification.MAX_FAILED_ATTEMPTS; i++) {
				adapter.recordFailure(saved.getId(), saved.getSendId());
			}

			assertThat(adapter.confirm(confirmed)).isFalse();
			assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getVerifiedAt()).isNull();
		}
	}

	// 확인 저장은 DB의 실제 현재 시각(clock_timestamp)으로 만료를 보므로, 확인 테스트는 지금을 기준으로 보낸다
	private static Instant now() {
		return Instant.now().truncatedTo(ChronoUnit.MILLIS);
	}

	@Test
	@DisplayName("#279-S7 이미 확인한 인증은 다시 확인되지 않고 처음 토큰이 남는다")
	void confirmOnlyOnce() {
		Instant sentAt = now();
		EmailVerification saved = adapter.save(sent("hash-1", sentAt));
		assertThat(adapter.confirm(saved.confirm("token-1", sentAt.plusSeconds(1)))).isTrue();

		assertThat(adapter.confirm(saved.confirm("token-2", sentAt.plusSeconds(2)))).isFalse();
		assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getTokenHash()).isEqualTo("token-1");
	}

	@Test
	@DisplayName("#279-S5 [경계] 서비스가 넘긴 확인 시각과 관계없이 저장 순간 DB 시각으로 만료를 판단한다")
	void confirmRejectsExpiredAtStore() {
		{
			Instant sentAt = now();
			EmailVerification saved = adapter.save(sent("hash-1", sentAt));
			// 서비스는 만료 전에 읽고 판단했다(도메인 검사 통과)
			EmailVerification confirmed = saved.confirm("token-hash", sentAt.plusSeconds(1));
			// 조회·줄 잠금 대기 사이에 만료 시각이 지났다
			jdbcTemplate.update("update email_verification set code_expires_at = clock_timestamp() - interval '1 millisecond'"
					+ " where email = ?", email);

			assertThat(adapter.confirm(confirmed)).as("DB 만료까지=%s", "-1밀리초").isFalse();
			assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getVerifiedAt()).isNull();
		}

		cleanUp();

		{
			Instant sentAt = now();
			EmailVerification saved = adapter.save(sent("hash-1", sentAt));
			jdbcTemplate.update("update email_verification set code_expires_at = clock_timestamp() + interval '1 minute'"
					+ " where email = ?", email);
			// 넘긴 확인 시각은 아주 옛날이어도 지금 DB 시각으로 만료 전이면 저장된다
			EmailVerification stale = EmailVerification.restore(saved.getId(), email, VerificationPurpose.SIGNUP, "hash-1",
					saved.getSendId(), 0, saved.getCodeExpiresAt(), sentAt, Instant.parse("2000-01-01T00:00:00Z"),
					"token-hash", Instant.parse("2000-01-01T00:30:00Z"), saved.getSendDate(), saved.getSendCount());

			assertThat(adapter.confirm(stale)).as("DB 만료까지=%s", "1분").isTrue();
		}
	}

	@Test
	@DisplayName("#279-S3 [동시성] 확인하는 사이 다시 받기로 발송이 바뀌었으면 예전 번호의 확인은 저장되지 않는다")
	void confirmRejectsAfterResend() {
		Instant sentAt = now();
		EmailVerification first = adapter.save(sent("hash-1", sentAt));
		EmailVerification confirmed = first.confirm("token-hash", sentAt.plusSeconds(1));
		assertThat(adapter.resend(sent("hash-2", sentAt.plusSeconds(60)), sentAt)).isTrue();

		assertThat(adapter.confirm(confirmed)).isFalse();
		EmailVerification loaded = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		assertThat(loaded.getCodeHash()).isEqualTo("hash-2");
		assertThat(loaded.getVerifiedAt()).isNull();
		assertThat(adapter.recordFailure(first.getId(), first.getSendId())).isFalse();
	}

	@Test
	@DisplayName("#279-S6 [장애] 바깥 트랜잭션이 롤백돼도 틀린 횟수는 따로 커밋되어 남는다")
	void failureSurvivesOuterRollback() {
		EmailVerification saved = adapter.save(sent("hash-1", now()));

		transaction.executeWithoutResult(status -> {
			assertThat(adapter.recordFailure(saved.getId(), saved.getSendId())).isTrue();
			status.setRollbackOnly();
		});

		assertThat(failedAttempts()).isEqualTo(1);
	}

	private int waitingForLock() {
		return jdbcTemplate.queryForObject("""
				select count(*) from pg_stat_activity
				where datname = current_database() and wait_event_type = 'Lock' and query ilike '%email_verification%'
				""", Integer.class);
	}

	@Test
	@DisplayName("#279-S5 [동시성] 줄 잠금 대기가 끝나면 만료 때는 저장을 거절하고 만료 전에는 저장한다")
	void confirmChecksExpiryAfterWaitingForLock() throws Exception {
		confirmAfterWaitingForLock("2 seconds", true);
		cleanUp();
		confirmAfterWaitingForLock("1 minute", false);
	}

	private void confirmAfterWaitingForLock(String interval, boolean expiresWhileWaiting) throws Exception {
		Instant sentAt = now();
		EmailVerification saved = adapter.save(sent("hash-1", sentAt));
		// 서비스는 만료 전에 읽고 판단했다
		EmailVerification confirmed = saved.confirm("token-hash", sentAt.plusSeconds(1));
		jdbcTemplate.update("update email_verification set code_expires_at = clock_timestamp() + cast(? as interval)"
				+ " where email = ?", interval, email);
		CountDownLatch locked = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			// 다른 트랜잭션이 줄을 잠그기만 하고, 나중에 바꾸지 않은 채 롤백한다
			Future<?> holder = pool.submit(() -> transaction.executeWithoutResult(status -> {
				jdbcTemplate.queryForList("select id from email_verification where email = ? for update", email);
				locked.countDown();
				try {
					release.await(30, TimeUnit.SECONDS);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
				status.setRollbackOnly();
			}));
			assertThat(locked.await(10, TimeUnit.SECONDS)).as("DB 만료까지=%s", interval).isTrue();

			Future<Boolean> confirming = pool.submit(() -> adapter.confirm(confirmed));
			// 확인이 잠금 대기에 들어간 것을 본 뒤, 만료 시각(2초)이 지날 때까지 잠금을 들고 있는다
			Awaitility.await().atMost(10, TimeUnit.SECONDS).until(() -> waitingForLock() > 0);
			if (expiresWhileWaiting) {
				Thread.sleep(2_500);
			}
			release.countDown();
			holder.get(10, TimeUnit.SECONDS);

			assertThat(confirming.get(10, TimeUnit.SECONDS))
					.as("잠금 대기 중 만료=%s", expiresWhileWaiting).isEqualTo(!expiresWhileWaiting);
		}
		finally {
			release.countDown();
			pool.shutdownNow();
		}
		if (expiresWhileWaiting) {
			assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getVerifiedAt()).isNull();
		}
	}


	@Test
	@DisplayName("#280-S2 저장하는 순간 그날 이미 5번 보낸 줄이면 다시 받기는 바뀌지 않고, 날짜가 바뀌면 1번으로 바뀐다")
	void resendStopsAtDailyLimit() {
		adapter.save(sent("hash-1", SENT_AT));
		LocalDate day = LocalDate.ofInstant(SENT_AT, SEOUL);
		jdbcTemplate.update("update email_verification set send_date = ?, send_count = 5 where email = ?", day, email);
		Instant now = SENT_AT.plus(EmailVerification.RESEND_AFTER);

		assertThat(adapter.resend(sent("hash-2", now), now.minus(EmailVerification.RESEND_AFTER))).isFalse();
		assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getCodeHash()).isEqualTo("hash-1");

		Instant nextDay = SENT_AT.plusSeconds(86_400);
		assertThat(adapter.resend(sent("hash-3", nextDay), nextDay.minus(EmailVerification.RESEND_AFTER))).isTrue();
		EmailVerification resent = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		assertThat(resent.getCodeHash()).isEqualTo("hash-3");
		assertThat(resent.getSendDate()).isEqualTo(day.plusDays(1));
		assertThat(resent.getSendCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-R5 #280 전에 만든 줄(send_date·send_count가 null)도 읽을 수 있고, 다시 받으면 그날 1번이 된다")
	void legacyRowIsReadable() {
		adapter.save(sent("hash-1", SENT_AT));
		jdbcTemplate.update("update email_verification set send_date = null, send_count = null where email = ?", email);

		EmailVerification legacy = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		assertThat(legacy.getSendDate()).isNull();
		assertThat(legacy.getSendCount()).isZero();

		Instant now = SENT_AT.plus(EmailVerification.RESEND_AFTER);
		EmailVerification fresh = legacy.resend("hash-2", now, LocalDate.ofInstant(now, SEOUL));
		assertThat(adapter.resend(fresh, SENT_AT)).isTrue();
		assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getSendCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-S2 그날 4번 보낸 줄에 다시 받기가 동시에 3번 와도 한 번만 바뀌어 5번이 된다")
	void concurrentResendAtFourCountsOnce() throws Exception {
		adapter.save(sent("hash-0", SENT_AT));
		LocalDate day = LocalDate.ofInstant(SENT_AT, SEOUL);
		jdbcTemplate.update("update email_verification set send_date = ?, send_count = 4 where email = ?", day, email);
		EmailVerification stored = adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow();
		Instant now = SENT_AT.plus(EmailVerification.RESEND_AFTER);
		int requests = 3;
		ExecutorService pool = Executors.newFixedThreadPool(requests);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<Boolean>> results = new ArrayList<>();
			for (int i = 0; i < requests; i++) {
				EmailVerification fresh = stored.resend("hash-" + (i + 1), now, day);
				results.add(pool.submit(() -> {
					start.await();
					return adapter.resend(fresh, now.minus(EmailVerification.RESEND_AFTER));
				}));
			}
			start.countDown();

			int changed = 0;
			for (Future<Boolean> result : results) {
				if (result.get(30, TimeUnit.SECONDS)) {
					changed++;
				}
			}
			assertThat(changed).isEqualTo(1);
		}
		finally {
			pool.shutdownNow();
		}
		assertThat(adapter.load(email, VerificationPurpose.SIGNUP).orElseThrow().getSendCount())
				.isEqualTo(EmailVerification.MAX_SENDS_PER_DAY);
	}
}
