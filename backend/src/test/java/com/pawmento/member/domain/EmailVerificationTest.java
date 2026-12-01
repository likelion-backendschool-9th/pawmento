package com.pawmento.member.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.LocalDate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.domain.exception.InvalidEmailVerificationException;

class EmailVerificationTest {
	private static final Instant NOW = Instant.parse("2026-11-26T09:00:00Z");
	// 한국 시간 날짜 (#280-R5)
	private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

	@Test
	@DisplayName("#279-S3 [경계] 다시 받기는 보낸 뒤 60초부터 된다 (59초는 안 되고 60초는 된다)")
	void resendAfterSixtySeconds() {
		EmailVerification verification = EmailVerification.send("a@test.com", VerificationPurpose.SIGNUP, "hash", NOW, TODAY);

		assertThat(verification.resendableAt()).isEqualTo(NOW.plusSeconds(60));
		assertThat(verification.canResendAt(NOW)).isFalse();
		assertThat(verification.canResendAt(NOW.plusSeconds(59))).isFalse();
		assertThat(verification.canResendAt(NOW.plusSeconds(60))).isTrue();
		assertThat(verification.canResendAt(NOW.plusSeconds(61))).isTrue();
	}

	@Test
	@DisplayName("#279-S6 [경계] 다섯 번 틀린 뒤에는 확인할 수 없다. 네 번까지는 된다")
	void cannotConfirmAfterFiveFailures() {
		Instant expires = NOW.plus(EmailVerification.CODE_VALID_FOR);
		EmailVerification fourFailures = EmailVerification.restore(7L, "a@test.com", VerificationPurpose.SIGNUP,
				"code-hash", "send-1", 4, expires, NOW, null, null, null, null, 0);
		EmailVerification fiveFailures = EmailVerification.restore(7L, "a@test.com", VerificationPurpose.SIGNUP,
				"code-hash", "send-1", 5, expires, NOW, null, null, null, null, 0);

		assertThat(fourFailures.isConfirmableAt(NOW)).isTrue();
		assertThat(fiveFailures.isConfirmableAt(NOW)).isFalse();
	}


	@Test
	@DisplayName("#280-R5 처음 보내면 그날(한국 시간) 1번으로 센다")
	void firstSendCountsOne() {
		EmailVerification verification = EmailVerification.send("a@test.com", VerificationPurpose.SIGNUP, "hash", NOW, TODAY);

		assertThat(verification.getSendDate()).isEqualTo(TODAY);
		assertThat(verification.getSendCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-R5 같은 날 다시 보내면 하나씩 오르고, 5번째 뒤에는 그날 더 보낼 수 없다")
	void sameDayResendCountsUpToFive() {
		EmailVerification verification = EmailVerification.send("a@test.com", VerificationPurpose.SIGNUP, "hash-1", NOW, TODAY);
		for (int i = 2; i <= EmailVerification.MAX_SENDS_PER_DAY; i++) {
			assertThat(verification.canSendOn(TODAY)).isTrue();
			verification = verification.resend("hash-" + i, NOW.plusSeconds(60L * i), TODAY);
			assertThat(verification.getSendCount()).isEqualTo(i);
		}

		EmailVerification fifth = verification;
		assertThat(fifth.canSendOn(TODAY)).isFalse();
		assertThatThrownBy(() -> fifth.resend("hash-6", NOW.plusSeconds(600), TODAY))
				.isInstanceOf(InvalidEmailVerificationException.class);
	}

	@Test
	@DisplayName("#280-R5 날짜가 바뀌면 5번을 다 썼어도 1번부터 다시 센다")
	void nextDayStartsOver() {
		EmailVerification fifth = EmailVerification.restore(7L, "a@test.com", VerificationPurpose.SIGNUP, "hash",
				"send-1", 0, NOW.plusSeconds(300), NOW, null, null, null, TODAY, EmailVerification.MAX_SENDS_PER_DAY);
		LocalDate tomorrow = TODAY.plusDays(1);

		assertThat(fifth.canSendOn(tomorrow)).isTrue();
		EmailVerification next = fifth.resend("new-hash", NOW.plusSeconds(86_400), tomorrow);
		assertThat(next.getSendDate()).isEqualTo(tomorrow);
		assertThat(next.getSendCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-R5 #280 전에 만든 줄(날짜 없음, 0번)은 다시 보내면 오늘 1번으로 센다")
	void legacyRowStartsAtOne() {
		EmailVerification legacy = EmailVerification.restore(7L, "a@test.com", VerificationPurpose.SIGNUP, "hash",
				"send-1", 0, NOW.plusSeconds(300), NOW, null, null, null, null, 0);

		assertThat(legacy.canSendOn(TODAY)).isTrue();
		EmailVerification next = legacy.resend("new-hash", NOW.plusSeconds(60), TODAY);
		assertThat(next.getSendDate()).isEqualTo(TODAY);
		assertThat(next.getSendCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("#280-R5 되살릴 때 날짜와 횟수가 맞지 않으면 거절한다 (날짜 없이 1번, 날짜 있는데 0번)")
	void restoreRejectsBrokenSendCount() {
		Instant expires = NOW.plusSeconds(300);
		assertThatThrownBy(() -> EmailVerification.restore(7L, "a@test.com", VerificationPurpose.SIGNUP, "hash",
				"send-1", 0, expires, NOW, null, null, null, null, 1))
				.isInstanceOf(InvalidEmailVerificationException.class);
		assertThatThrownBy(() -> EmailVerification.restore(7L, "a@test.com", VerificationPurpose.SIGNUP, "hash",
				"send-1", 0, expires, NOW, null, null, null, TODAY, 0))
				.isInstanceOf(InvalidEmailVerificationException.class);
	}
}
