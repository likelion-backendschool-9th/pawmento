package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.exception.InvalidVerificationCodeException;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationCommand;
import com.pawmento.member.application.port.in.ConfirmEmailVerificationResult;
import com.pawmento.member.application.port.out.ConfirmEmailVerificationPort;
import com.pawmento.member.application.port.out.LoadEmailVerificationPort;
import com.pawmento.member.application.port.out.RecordEmailVerificationFailurePort;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.VerificationPurpose;
import com.pawmento.support.TestClock;

class ConfirmEmailVerificationServiceTest {
	private static final Instant SENT_AT = Instant.parse("2026-11-26T09:00:00Z");
	private static final Instant NOW = SENT_AT.plusSeconds(120);
	private static final String EMAIL = "a@test.com";

	private final LoadEmailVerificationPort loadPort = mock(LoadEmailVerificationPort.class);
	private final RecordEmailVerificationFailurePort failurePort = mock(RecordEmailVerificationFailurePort.class);
	private final ConfirmEmailVerificationPort confirmPort = mock(ConfirmEmailVerificationPort.class);
	private final VerificationCodes codes = new VerificationCodes("test-secret");

	private final ConfirmEmailVerificationService service = new ConfirmEmailVerificationService(loadPort, failurePort,
			confirmPort, codes, Clock.fixed(NOW, ZoneOffset.UTC));

	private EmailVerification stored(String code, int failedAttempts) {
		return EmailVerification.restore(7L, EMAIL, VerificationPurpose.SIGNUP, codes.hash(code), "send-1",
				failedAttempts, SENT_AT.plus(EmailVerification.CODE_VALID_FOR), SENT_AT, null, null, null, null, 0);
	}

	private static ConfirmEmailVerificationCommand confirm(String email, String code) {
		return new ConfirmEmailVerificationCommand(email, "SIGNUP", code);
	}

	@Test
	@DisplayName("#279-S6 [동시성] 읽은 뒤 다시 받기·다섯 번째 실패·다른 확인으로 저장이 거절되면 400이고 토큰을 주지 않는다")
	void lostConfirmRaceIsSameError() {
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(stored("123456", 4)));
		when(confirmPort.confirm(any())).thenReturn(false);

		assertThatThrownBy(() -> service.confirm(confirm(EMAIL, "123456")))
				.isInstanceOf(InvalidVerificationCodeException.class);

		verifyNoInteractions(failurePort);
	}

	@Test
	@DisplayName("#279-S12 확인 저장에 5초가 걸리면 토큰의 남은 초는 저장이 끝난 시각 기준으로 1795초다")
	void tokenSecondsLeftCountFromAfterStore() {
		TestClock clock = new TestClock();
		clock.setInstant(NOW);
		ConfirmEmailVerificationService service = new ConfirmEmailVerificationService(loadPort, failurePort,
				confirmPort, codes, clock);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(stored("123456", 0)));
		when(confirmPort.confirm(any())).thenAnswer(call -> {
			// 줄 잠금을 기다리는 동안 5초가 흐른다
			clock.setInstant(clock.instant().plus(Duration.ofSeconds(5)));
			return true;
		});

		ConfirmEmailVerificationResult result = service.confirm(confirm(EMAIL, "123456"));

		assertThat(result.expiresAt()).isEqualTo(NOW.plus(EmailVerification.TOKEN_VALID_FOR));
		assertThat(result.expiresInSeconds()).isEqualTo(1795);
	}


	private EmailVerification storedFor(VerificationPurpose purpose, String code) {
		return EmailVerification.restore(7L, EMAIL, purpose, codes.hash(code), "send-1", 0,
				SENT_AT.plus(EmailVerification.CODE_VALID_FOR), SENT_AT, null, null, null, null, 0);
	}


	@Test
	@DisplayName("#280-S9 PASSWORD_RESET으로 확인하면 PASSWORD_RESET 줄로 확인해 토큰을 받는다")
	void passwordResetConfirmUsesResetRow() {
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET))
				.thenReturn(Optional.of(storedFor(VerificationPurpose.PASSWORD_RESET, "123456")));
		when(confirmPort.confirm(any())).thenReturn(true);

		ConfirmEmailVerificationResult result = service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456"));

		assertThat(result.verificationToken()).hasSize(43);
	}

	@Test
	@DisplayName("#280-S9 PASSWORD_RESET으로 확인하면 SET_PASSWORD 줄은 찾지 않는다. 소셜 전용 회원의 남은 처음 설정 번호로는 토큰을 받지 못한다 (고침 #891)")
	void passwordResetConfirmNeverUsesSetPasswordRow() {
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456")))
				.isInstanceOf(InvalidVerificationCodeException.class);

		verify(loadPort).load(EMAIL, VerificationPurpose.PASSWORD_RESET);
		verify(loadPort, never()).load(EMAIL, VerificationPurpose.SET_PASSWORD);
		verifyNoInteractions(confirmPort);
	}

	@Test
	@DisplayName("#280-S9 [보안] 번호를 받지 않은 이메일은 가입 여부를 보지 않고 같은 400이고 조회와 실패 기록을 한 번씩 한다")
	void passwordResetConfirmWithoutRowLooksTheSame() {
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456")))
				.isInstanceOf(InvalidVerificationCodeException.class)
				.hasMessage("인증번호가 맞지 않거나 만료됐어요.");
		verify(loadPort).load(EMAIL, VerificationPurpose.PASSWORD_RESET);
		verify(failurePort).recordFailure(0L, "");
		verifyNoInteractions(confirmPort);
	}

}
