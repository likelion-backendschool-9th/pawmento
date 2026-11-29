package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.exception.EmailVerificationRequiredException;
import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.in.ResetPasswordCommand;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.ChangePasswordPort;
import com.pawmento.member.application.port.out.HashPasswordPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.SendPasswordChangeMailPort;
import com.pawmento.member.application.port.out.UseEmailVerificationTokenPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.VerificationPurpose;

class ResetPasswordServiceTest {
	private static final Instant NOW = Instant.parse("2026-11-26T09:00:00Z");
	private static final String EMAIL = "a@test.com";
	private static final String UA = "test-agent";

	private final LoadMemberPort loadMemberPort = mock(LoadMemberPort.class);
	private final HashPasswordPort passwordHasher = mock(HashPasswordPort.class);
	private final UseEmailVerificationTokenPort useTokenPort = mock(UseEmailVerificationTokenPort.class);
	private final ChangePasswordPort changePasswordPort = mock(ChangePasswordPort.class);
	private final SendPasswordChangeMailPort changedMailPort = mock(SendPasswordChangeMailPort.class);
	private final VerificationCodes codes = new VerificationCodes("test-secret");
	// 트랜잭션 없이 콜백만 그 자리에서 실행한다. 롤백은 시나리오 테스트가 실제 DB로 확인한다
	private final TransactionTemplate transaction = new TransactionTemplate() {
		@Override
		public <T> T execute(org.springframework.transaction.support.TransactionCallback<T> action) {
			return action.doInTransaction(null);
		}
	};
	private final BackgroundTaskPort backgroundTasks = Runnable::run;

	private final ResetPasswordService service = new ResetPasswordService(loadMemberPort, passwordHasher, useTokenPort,
			changePasswordPort, changedMailPort, backgroundTasks, codes, transaction, Clock.fixed(NOW, ZoneOffset.UTC));

	private static Member member(String passwordHash) {
		return Member.restore(3L, EMAIL, passwordHash, "보호자", "0001", MemberRole.USER, NOW.minusSeconds(86_400), null);
	}

	private static ResetPasswordCommand reset(String email, String token) {
		return new ResetPasswordCommand(email, token, "newpass456", UA);
	}

	@Test
	@DisplayName("#280-S10 비밀번호가 있는 회원은 PASSWORD_RESET 토큰을 쓰고 새 해시로 바꾸며, \"변경\" 알림 메일을 보낸다")
	void resetsPasswordOfMember() {
		when(passwordHasher.hash("newpass456")).thenReturn("new-hash");
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("old-hash")));
		when(useTokenPort.use(EMAIL, VerificationPurpose.PASSWORD_RESET, codes.hash("token-1"), NOW)).thenReturn(true);
		when(changePasswordPort.changePassword(3L, "new-hash")).thenReturn(true);

		service.reset(reset(" A@Test.com ", "token-1"));

		verify(changePasswordPort).changePassword(3L, "new-hash");
		verify(changedMailPort).send(EMAIL, false, new MailRequestOrigin(NOW, UA));
	}

	@Test
	@DisplayName("#280-S11 소셜로만 가입한 회원은 SET_PASSWORD 토큰을 쓰고 비밀번호를 처음 정하며, \"설정\" 알림 메일을 보낸다")
	void setsPasswordOfSocialOnlyMember() {
		when(passwordHasher.hash("newpass456")).thenReturn("new-hash");
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member(null)));
		when(useTokenPort.use(EMAIL, VerificationPurpose.SET_PASSWORD, codes.hash("token-1"), NOW)).thenReturn(true);
		when(changePasswordPort.changePassword(3L, "new-hash")).thenReturn(true);

		service.reset(reset(EMAIL, "token-1"));

		verify(useTokenPort).use(EMAIL, VerificationPurpose.SET_PASSWORD, codes.hash("token-1"), NOW);
		verify(changedMailPort).send(EMAIL, true, new MailRequestOrigin(NOW, UA));
	}

	@Test
	@DisplayName("#280-S12 토큰이 비어 있으면 해시나 DB 연결 전에 400이다")
	void blankTokenIsRejectedFirst() {
		for (String token : new String[] { null, "", "  " }) {
			assertThatThrownBy(() -> service.reset(reset(EMAIL, token)))
					.isInstanceOf(EmailVerificationRequiredException.class)
					.hasMessage("이메일 인증을 다시 해 주세요.");
		}
		verifyNoInteractions(passwordHasher, loadMemberPort, useTokenPort, changePasswordPort, changedMailPort);
	}

	@Test
	@DisplayName("#280-S12 토큰이 맞지 않으면(0줄) 400이고 비밀번호를 바꾸지도 알림을 보내지도 않는다")
	void wrongTokenChangesNothing() {
		when(passwordHasher.hash("newpass456")).thenReturn("new-hash");
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("old-hash")));
		when(useTokenPort.use(anyString(), any(), anyString(), any())).thenReturn(false);

		assertThatThrownBy(() -> service.reset(reset(EMAIL, "wrong")))
				.isInstanceOf(EmailVerificationRequiredException.class);

		verify(changePasswordPort, never()).changePassword(anyLong(), anyString());
		verifyNoInteractions(changedMailPort);
	}

	@Test
	@DisplayName("#280-S12 가입되지 않은 이메일도 BCrypt·회원 찾기·토큰 사용을 같은 순서로 한 번씩 한 뒤 같은 400이다 (걸리는 시간으로 가입 여부를 알 수 없게)")
	void strangerDoesTheSameWork() {
		when(passwordHasher.hash("newpass456")).thenReturn("new-hash");
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.empty());
		when(useTokenPort.use(anyString(), any(), anyString(), any())).thenReturn(false);

		assertThatThrownBy(() -> service.reset(reset(EMAIL, "token-1")))
				.isInstanceOf(EmailVerificationRequiredException.class)
				.hasMessage("이메일 인증을 다시 해 주세요.");

		InOrder order = inOrder(passwordHasher, loadMemberPort, useTokenPort);
		order.verify(passwordHasher).hash("newpass456");
		order.verify(loadMemberPort).loadByEmail(EMAIL);
		order.verify(useTokenPort).use(EMAIL, VerificationPurpose.PASSWORD_RESET, codes.hash("token-1"), NOW);
		verifyNoInteractions(changePasswordPort, changedMailPort);
	}

	@Test
	@DisplayName("#280-S15 알림 메일이 실패해도 예외를 밖으로 던지지 않는다. 비밀번호는 이미 바뀌었다")
	void mailFailureKeepsChange() {
		when(passwordHasher.hash("newpass456")).thenReturn("new-hash");
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("old-hash")));
		when(useTokenPort.use(anyString(), any(), anyString(), any())).thenReturn(true);
		when(changePasswordPort.changePassword(3L, "new-hash")).thenReturn(true);
		doThrow(new VerificationMailUnavailableException(new RuntimeException("smtp")))
				.when(changedMailPort).send(anyString(), anyBoolean(), any());

		service.reset(reset(EMAIL, "token-1"));

		verify(changePasswordPort).changePassword(3L, "new-hash");
	}

	@Test
	@DisplayName("#280-R8 알림 메일은 뒤에서 보낸다. 맡기기만 하고 돌아온다")
	void mailIsSentInBackground() {
		java.util.List<Runnable> queued = new java.util.ArrayList<>();
		ResetPasswordService queuing = new ResetPasswordService(loadMemberPort, passwordHasher, useTokenPort,
				changePasswordPort, changedMailPort, queued::add, codes, transaction, Clock.fixed(NOW, ZoneOffset.UTC));
		when(passwordHasher.hash("newpass456")).thenReturn("new-hash");
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("old-hash")));
		when(useTokenPort.use(anyString(), any(), anyString(), any())).thenReturn(true);
		when(changePasswordPort.changePassword(3L, "new-hash")).thenReturn(true);

		queuing.reset(reset(EMAIL, "token-1"));

		assertThat(queued).hasSize(1);
		verifyNoInteractions(changedMailPort);
		queued.get(0).run();
		verify(changedMailPort).send(EMAIL, false, new MailRequestOrigin(NOW, UA));
	}

}
