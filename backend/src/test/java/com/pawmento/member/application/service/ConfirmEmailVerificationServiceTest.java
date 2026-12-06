package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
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
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.RecordEmailVerificationFailurePort;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.SignupCompletion;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.MemberStatus;
import com.pawmento.member.domain.VerificationPurpose;
import com.pawmento.support.TestClock;

class ConfirmEmailVerificationServiceTest {
	private static final Instant SENT_AT = Instant.parse("2026-11-26T09:00:00Z");
	private static final Instant NOW = SENT_AT.plusSeconds(120);
	private static final String EMAIL = "a@test.com";

	private final LoadEmailVerificationPort loadPort = mock(LoadEmailVerificationPort.class);
	private final RecordEmailVerificationFailurePort failurePort = mock(RecordEmailVerificationFailurePort.class);
	private final ConfirmEmailVerificationPort confirmPort = mock(ConfirmEmailVerificationPort.class);
	private final LoadMemberPort loadMemberPort = mock(LoadMemberPort.class);
	private final VerificationCodes codes = new VerificationCodes("test-secret");

	private final ConfirmEmailVerificationService service = new ConfirmEmailVerificationService(loadPort, failurePort,
			confirmPort, loadMemberPort, codes, Clock.fixed(NOW, ZoneOffset.UTC));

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
				confirmPort, loadMemberPort, codes, clock);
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

	private static Member member(String passwordHash) {
		return Member.restore(3L, EMAIL, passwordHash, "보호자", "0001", MemberRole.USER, SENT_AT.minusSeconds(86_400), null,
				MemberStatus.ACTIVE, null, 1, null, null, 0L, SignupCompletion.UNKNOWN, null);
	}

	@Test
	@DisplayName("#280-S9 PASSWORD_RESET으로 확인하면 비밀번호가 있는 회원은 PASSWORD_RESET 줄로 확인해 토큰을 받는다")
	void passwordResetConfirmUsesResetRow() {
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET))
				.thenReturn(Optional.of(storedFor(VerificationPurpose.PASSWORD_RESET, "123456")));
		when(confirmPort.confirm(any())).thenReturn(true);

		ConfirmEmailVerificationResult result = service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456"));

		assertThat(result.verificationToken()).hasSize(43);
	}

	@Test
	@DisplayName("#280-S9 소셜로만 가입한 회원은 화면이 PASSWORD_RESET으로 확인해도 SET_PASSWORD 줄로 확인한다 (Q4)")
	void passwordResetConfirmUsesSetPasswordRowForSocialOnly() {
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member(null)));
		when(loadPort.load(EMAIL, VerificationPurpose.SET_PASSWORD))
				.thenReturn(Optional.of(storedFor(VerificationPurpose.SET_PASSWORD, "123456")));
		when(confirmPort.confirm(any())).thenReturn(true);

		service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456"));

		verify(loadPort).load(EMAIL, VerificationPurpose.SET_PASSWORD);
		verify(loadPort, never()).load(EMAIL, VerificationPurpose.PASSWORD_RESET);
	}

	@Test
	@DisplayName("#280-S9 [보안] 번호를 받지 않은 이메일은 가입 여부와 관계없이 같은 400이고 조회와 실패 기록을 한 번씩 한다")
	void passwordResetConfirmWithoutRowLooksTheSame() {
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456")))
				.as("가입한 이메일=%s", false)
				.isInstanceOf(InvalidVerificationCodeException.class)
				.hasMessage("인증번호가 맞지 않거나 만료됐어요.");
		verify(loadPort).load(EMAIL, VerificationPurpose.PASSWORD_RESET);
		verify(failurePort).recordFailure(0L, "");
		verifyNoInteractions(confirmPort);

		clearInvocations(loadMemberPort, loadPort, failurePort, confirmPort);

		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> service.confirm(new ConfirmEmailVerificationCommand(EMAIL, "PASSWORD_RESET", "123456")))
				.as("가입한 이메일=%s", true)
				.isInstanceOf(InvalidVerificationCodeException.class)
				.hasMessage("인증번호가 맞지 않거나 만료됐어요.");

		verify(loadMemberPort).loadByEmail(EMAIL);
		verify(loadPort).load(EMAIL, VerificationPurpose.PASSWORD_RESET);
		verify(failurePort).recordFailure(0L, "");
		verifyNoInteractions(confirmPort);
	}

}
