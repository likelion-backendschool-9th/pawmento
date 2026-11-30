package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.doAnswer;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.random.RandomGenerator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.pawmento.member.application.exception.DuplicateEmailException;
import com.pawmento.member.application.exception.EmailVerificationConflictException;
import com.pawmento.member.application.exception.EmailVerificationDailyLimitException;
import com.pawmento.member.application.exception.UnsupportedVerificationPurposeException;
import com.pawmento.member.application.exception.VerificationMailUnavailableException;
import com.pawmento.member.application.port.in.SendEmailVerificationCommand;
import com.pawmento.member.application.port.in.SendEmailVerificationResult;
import com.pawmento.member.application.port.out.ReleaseEmailVerificationPort;
import com.pawmento.member.application.port.out.ExistsMemberPort;
import com.pawmento.member.application.port.out.LoadEmailVerificationPort;
import com.pawmento.member.application.port.out.ResendEmailVerificationPort;
import com.pawmento.member.application.port.out.SaveEmailVerificationPort;
import com.pawmento.member.application.port.out.SendVerificationMailPort;
import com.pawmento.member.application.port.out.MailRequestOrigin;
import com.pawmento.member.application.port.out.BackgroundTaskPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.MemberStatus;
import com.pawmento.member.domain.VerificationPurpose;

class SendEmailVerificationServiceTest {
	private static final Instant NOW = Instant.parse("2026-11-26T09:00:00Z");
	// 한국 시간 날짜 (#280-R5)
	private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);
	private static final String EMAIL = "a@test.com";
	private static final String UA = "test-agent";
	private static final MailRequestOrigin ORIGIN = new MailRequestOrigin(NOW, UA);

	private final ExistsMemberPort members = mock(ExistsMemberPort.class);
	private final LoadEmailVerificationPort loadPort = mock(LoadEmailVerificationPort.class);
	private final SaveEmailVerificationPort savePort = mock(SaveEmailVerificationPort.class);
	private final ResendEmailVerificationPort resendPort = mock(ResendEmailVerificationPort.class);
	private final ReleaseEmailVerificationPort releasePort = mock(ReleaseEmailVerificationPort.class);
	private final SendVerificationMailPort mailPort = mock(SendVerificationMailPort.class);
	private final LoadMemberPort loadMemberPort = mock(LoadMemberPort.class);
	// 기본은 받자마자 그 자리에서 실행한다. 뒤로 미루는지 보는 테스트는 queued::add로 바꾼다
	private BackgroundTaskPort backgroundTasks = Runnable::run;
	private final List<Runnable> queued = new ArrayList<>();

	private VerificationCodes codes;

	private SendEmailVerificationService service(Integer... drawn) {
		codes = new VerificationCodes("test-secret", scripted(drawn));

		return new SendEmailVerificationService(members, loadPort, savePort, resendPort, releasePort, mailPort, loadMemberPort, backgroundTasks, codes,
				Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private EmailVerification stored(String code, Instant sentAt) {
		return EmailVerification.restore(7L, EMAIL, VerificationPurpose.SIGNUP, codes.hash(code), "send-old", 2,
				sentAt.plus(EmailVerification.CODE_VALID_FOR), sentAt, null, null, null, null, 0);
	}

	private static SendEmailVerificationCommand signup(String email) {
		return new SendEmailVerificationCommand(email, "SIGNUP", UA);
	}

	@Test
	@DisplayName("#279-S1 처음 보내면 소문자 이메일로 번호 해시를 저장하고, 원문 번호는 메일로만 보낸다")
	void firstSendSavesHashAndMailsCode() {
		SendEmailVerificationService service = service(123_456);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenAnswer(call -> {
			EmailVerification v = call.getArgument(0);
			return EmailVerification.restore(1L, v.getEmail(), v.getPurpose(), v.getCodeHash(), v.getSendId(),
					v.getFailedAttempts(), v.getCodeExpiresAt(), v.getSentAt(), null, null, null, v.getSendDate(), v.getSendCount());
		});

		SendEmailVerificationResult result = service.send(signup(" A@Test.com "));

		ArgumentCaptor<EmailVerification> saved = ArgumentCaptor.forClass(EmailVerification.class);
		verify(savePort).save(saved.capture());
		assertThat(saved.getValue().getEmail()).isEqualTo(EMAIL);
		assertThat(saved.getValue().getCodeHash()).isEqualTo(codes.hash("123456")).isNotEqualTo("123456");
		verify(members).existsByEmail(EMAIL);
		verify(mailPort).send(EMAIL, VerificationPurpose.SIGNUP, "123456", NOW.plus(EmailVerification.CODE_VALID_FOR), ORIGIN);
		verify(resendPort, never()).resend(any(), any());
		assertThat(result.email()).isEqualTo(EMAIL);
		assertThat(result.expiresAt()).isEqualTo(NOW.plus(EmailVerification.CODE_VALID_FOR));
		assertThat(result.retryAfter()).isEqualTo(NOW.plus(EmailVerification.RESEND_AFTER));
		// 화면이 기기 시계와 상관없이 카운트다운하도록 남은 초도 준다 (#279-S12)
		assertThat(result.expiresInSeconds()).isEqualTo(EmailVerification.CODE_VALID_FOR.toSeconds());
		assertThat(result.retryAfterSeconds()).isEqualTo(EmailVerification.RESEND_AFTER.toSeconds());
	}

	@Test
	@DisplayName("#279-S2 이미 가입된 이메일이면 409이고 저장하지도 메일을 보내지도 않는다")
	void registeredEmailIsRejected() {
		SendEmailVerificationService service = service(123_456);
		when(members.existsByEmail(EMAIL)).thenReturn(true);

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isInstanceOf(DuplicateEmailException.class);

		verifyNoInteractions(loadPort, savePort, resendPort, releasePort, mailPort);
	}

	@Test
	@DisplayName("#279-S1 이번에는 가입 인증만 받는다. 다른 용도나 빈 용도는 400이고 아무것도 하지 않는다")
	void otherPurposesAreRejected() {
		SendEmailVerificationService service = service(123_456);

		for (String purpose : new String[] { "SET_PASSWORD", "signup", "", null }) {
			assertThatThrownBy(() -> service.send(new SendEmailVerificationCommand(EMAIL, purpose, UA)))
					.isInstanceOf(UnsupportedVerificationPurposeException.class);
		}
		verifyNoInteractions(members, loadPort, savePort, resendPort, releasePort, mailPort);
	}

	@Test
	@DisplayName("#279-S3 보낸 지 60초가 안 됐으면 409이고 번호를 바꾸지도 메일을 보내지도 않는다")
	void resendWithinIntervalIsRejected() {
		SendEmailVerificationService service = service(654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(stored("123456", NOW.minusSeconds(59))));

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isInstanceOf(EmailVerificationConflictException.class);

		verify(resendPort, never()).resend(any(), any());
		verify(savePort, never()).save(any());
		verifyNoInteractions(mailPort);
	}

	@Test
	@DisplayName("#279-S3 60초가 지났으면 같은 줄에 직전과 다른 번호를 저장하고 그 번호를 보낸다")
	void resendAfterIntervalReplacesCode() {
		// 직전 번호 123456이 또 뽑히면 다시 뽑아 654321을 쓴다
		SendEmailVerificationService service = service(123_456, 123_456, 654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(stored("123456", NOW.minusSeconds(60))));
		when(resendPort.resend(any(), any())).thenReturn(true);

		SendEmailVerificationResult result = service.send(signup(EMAIL));

		ArgumentCaptor<EmailVerification> fresh = ArgumentCaptor.forClass(EmailVerification.class);
		verify(resendPort).resend(fresh.capture(), eq(NOW.minus(EmailVerification.RESEND_AFTER)));
		assertThat(fresh.getValue().getId()).isEqualTo(7L);
		assertThat(fresh.getValue().getCodeHash()).isEqualTo(codes.hash("654321"));
		assertThat(fresh.getValue().getSendId()).isNotEqualTo("send-old");
		assertThat(fresh.getValue().getFailedAttempts()).isZero();
		verify(mailPort).send(EMAIL, VerificationPurpose.SIGNUP, "654321", NOW.plus(EmailVerification.CODE_VALID_FOR), ORIGIN);
		verify(savePort, never()).save(any());
		assertThat(result.retryAfter()).isEqualTo(NOW.plus(EmailVerification.RESEND_AFTER));
		assertThat(result.expiresInSeconds()).isEqualTo(300);
		assertThat(result.retryAfterSeconds()).isEqualTo(60);
	}

	@Test
	@DisplayName("#279-S3 다시 받기가 동시에 와서 다른 요청이 먼저 바꿨으면 409이고 메일을 보내지 않는다")
	void lostResendRaceIsRejected() {
		SendEmailVerificationService service = service(654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(stored("123456", NOW.minusSeconds(60))));
		when(resendPort.resend(any(), any())).thenReturn(false);

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isInstanceOf(EmailVerificationConflictException.class);

		verifyNoInteractions(mailPort, releasePort);
	}

	@Test
	@DisplayName("#279-S3 처음 보내기가 동시에 와서 저장이 유일 제약에 걸리면 409이고 메일을 보내지 않는다")
	void lostFirstSendRaceIsRejected() {
		SendEmailVerificationService service = service(123_456);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenThrow(new EmailVerificationConflictException());

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isInstanceOf(EmailVerificationConflictException.class);

		verifyNoInteractions(mailPort, releasePort);
	}

	@Test
	@DisplayName("#279-S4 메일을 보내지 못하면 방금 저장한 발송만 풀어 주고 503 예외를 그대로 던진다")
	void mailFailureDeletesThisSend() {
		SendEmailVerificationService service = service(123_456);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenAnswer(call -> {
			EmailVerification v = call.getArgument(0);
			return EmailVerification.restore(1L, v.getEmail(), v.getPurpose(), v.getCodeHash(), v.getSendId(),
					v.getFailedAttempts(), v.getCodeExpiresAt(), v.getSentAt(), null, null, null, v.getSendDate(), v.getSendCount());
		});
		VerificationMailUnavailableException failure = new VerificationMailUnavailableException(new RuntimeException("smtp"));
		doThrow(failure).when(mailPort).send(anyString(), any(), anyString(), any(), any());

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isSameAs(failure);

		ArgumentCaptor<EmailVerification> saved = ArgumentCaptor.forClass(EmailVerification.class);
		verify(savePort).save(saved.capture());
		verify(releasePort).release(eq(1L), eq(saved.getValue().getSendId()), eq(NOW));
	}

	@Test
	@DisplayName("#279-S4 다시 받기에서 메일을 보내지 못하면 새 발송의 식별자로 풀어 준다 (고침 #280: 지우지 않음)")
	void mailFailureOnResendReleasesNewSend() {
		SendEmailVerificationService service = service(654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(stored("123456", NOW.minusSeconds(60))));
		when(resendPort.resend(any(), any())).thenReturn(true);
		doThrow(new VerificationMailUnavailableException(new RuntimeException("smtp")))
				.when(mailPort).send(anyString(), any(), anyString(), any(), any());

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isInstanceOf(VerificationMailUnavailableException.class);

		ArgumentCaptor<EmailVerification> fresh = ArgumentCaptor.forClass(EmailVerification.class);
		verify(resendPort).resend(fresh.capture(), any());
		verify(releasePort).release(eq(7L), eq(fresh.getValue().getSendId()), eq(NOW));
		verify(releasePort, never()).release(eq(7L), eq("send-old"), any());
	}

	@Test
	@DisplayName("#279-S12 메일 발송에 5초가 걸리면 남은 초는 발송이 끝난 시각 기준으로 295초·55초다")
	void secondsLeftCountFromAfterMailIsSent() {
		MovingClock clock = new MovingClock(NOW);
		codes = new VerificationCodes("test-secret", scripted(123_456));
		SendEmailVerificationService service = new SendEmailVerificationService(members, loadPort, savePort, resendPort,
				releasePort, mailPort, loadMemberPort, backgroundTasks, codes, clock);

		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenAnswer(call -> call.getArgument(0));
		doAnswer(call -> {
			clock.advance(Duration.ofSeconds(5));
			return null;
		}).when(mailPort).send(anyString(), any(), anyString(), any(), any());

		SendEmailVerificationResult result = service.send(signup(EMAIL));

		// 만료 시각은 요청 시각 기준 그대로이고, 남은 초만 응답 시각 기준이다
		assertThat(result.expiresAt()).isEqualTo(NOW.plus(EmailVerification.CODE_VALID_FOR));
		assertThat(result.retryAfter()).isEqualTo(NOW.plus(EmailVerification.RESEND_AFTER));
		assertThat(result.expiresInSeconds()).isEqualTo(295);
		assertThat(result.retryAfterSeconds()).isEqualTo(55);
	}

	@Test
	@DisplayName("#279-S12 남은 시간이 초로 딱 떨어지지 않으면 만료는 버리고 다시 받기는 올려, 버튼이 서버보다 일찍 열리지 않는다")
	void resendWaitRoundsUpAndExpiryRoundsDown() {
		MovingClock clock = new MovingClock(NOW);
		codes = new VerificationCodes("test-secret", scripted(123_456));
		SendEmailVerificationService service = new SendEmailVerificationService(members, loadPort, savePort, resendPort,
				releasePort, mailPort, loadMemberPort, backgroundTasks, codes, clock);

		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenAnswer(call -> call.getArgument(0));
		doAnswer(call -> {
			clock.advance(Duration.ofMillis(200));
			return null;
		}).when(mailPort).send(anyString(), any(), anyString(), any(), any());

		SendEmailVerificationResult result = service.send(signup(EMAIL));

		// 만료까지 299.8초 → 299초, 다시 받기까지 59.8초 → 60초
		assertThat(result.expiresInSeconds()).isEqualTo(299);
		assertThat(result.retryAfterSeconds()).isEqualTo(60);
		// 화면이 응답 시각에 더해 버튼을 여는 시각은 서버의 다시 받기 시각보다 앞서지 않는다
		assertThat(clock.instant().plusSeconds(result.retryAfterSeconds())).isAfterOrEqualTo(result.retryAfter());
	}

	@Test
	@DisplayName("#279-S12 메일 발송이 다시 받기 간격보다 오래 걸리면 남은 초는 음수가 아니라 0이다")
	void secondsLeftNeverGoBelowZero() {
		MovingClock clock = new MovingClock(NOW);
		codes = new VerificationCodes("test-secret", scripted(123_456));
		SendEmailVerificationService service = new SendEmailVerificationService(members, loadPort, savePort, resendPort,
				releasePort, mailPort, loadMemberPort, backgroundTasks, codes, clock);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenAnswer(call -> call.getArgument(0));
		doAnswer(call -> {
			clock.advance(Duration.ofSeconds(70));
			return null;
		}).when(mailPort).send(anyString(), any(), anyString(), any(), any());

		SendEmailVerificationResult result = service.send(signup(EMAIL));

		assertThat(result.expiresInSeconds()).isEqualTo(230);
		assertThat(result.retryAfterSeconds()).isZero();
	}

	// 정해 둔 순서대로 번호를 뽑는 가짜 난수
	private static RandomGenerator scripted(Integer... values) {
		Iterator<Integer> next = List.of(values).iterator();
		return new RandomGenerator() {
			@Override
			public long nextLong() {
				throw new UnsupportedOperationException();
			}

			@Override
			public int nextInt(int bound) {
				return next.next();
			}
		};
	}


	private EmailVerification storedToday(String code, Instant sentAt, LocalDate sendDate, int sendCount) {
		return EmailVerification.restore(7L, EMAIL, VerificationPurpose.SIGNUP, codes.hash(code), "send-old", 0,
				sentAt.plus(EmailVerification.CODE_VALID_FOR), sentAt, null, null, null, sendDate, sendCount);
	}

	private SendEmailVerificationService serviceAt(Instant now, Integer... drawn) {
		codes = new VerificationCodes("test-secret", scripted(drawn));

		return new SendEmailVerificationService(members, loadPort, savePort, resendPort, releasePort, mailPort, loadMemberPort, backgroundTasks, codes,
				Clock.fixed(now, ZoneOffset.UTC));
	}

	@Test
	@DisplayName("#280-S1 오늘 이미 5번 보냈으면 60초가 지나도 409 \"하루 5번\"이고, 번호를 바꾸지도 메일을 보내지도 않는다")
	void dailyLimitRejectsSixthSend() {
		SendEmailVerificationService service = service(654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP))
				.thenReturn(Optional.of(storedToday("123456", NOW.minusSeconds(60), TODAY, EmailVerification.MAX_SENDS_PER_DAY)));

		assertThatThrownBy(() -> service.send(signup(EMAIL)))
				.isInstanceOf(EmailVerificationDailyLimitException.class)
				.hasMessage("인증번호는 하루 5번까지 받을 수 있어요. 내일 다시 요청해 주세요.");

		verify(resendPort, never()).resend(any(), any());
		verifyNoInteractions(mailPort);
	}

	@Test
	@DisplayName("#280-S1 60초 안이면 하루 상한보다 먼저 \"잠시 후 다시\" 409다")
	void intervalIsCheckedBeforeDailyLimit() {
		SendEmailVerificationService service = service(654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP))
				.thenReturn(Optional.of(storedToday("123456", NOW.minusSeconds(10), TODAY, EmailVerification.MAX_SENDS_PER_DAY)));

		assertThatThrownBy(() -> service.send(signup(EMAIL))).isInstanceOf(EmailVerificationConflictException.class);
	}

	@Test
	@DisplayName("#280-S1 날짜는 한국 시간으로 센다. 23:59:59에는 막히고, 자정이 지나면 그날 1번으로 보낸다")
	void dayChangesAtSeoulMidnight() {
		LocalDate nov26 = LocalDate.of(2026, 11, 26);
		// 한국 시간 2026-11-26 23:59:59 = UTC 14:59:59
		Instant beforeMidnight = Instant.parse("2026-11-26T14:59:59Z");
		SendEmailVerificationService late = serviceAt(beforeMidnight, 654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(
				storedToday("123456", beforeMidnight.minusSeconds(120), nov26, EmailVerification.MAX_SENDS_PER_DAY)));
		assertThatThrownBy(() -> late.send(signup(EMAIL))).isInstanceOf(EmailVerificationDailyLimitException.class);

		// 한국 시간 2026-11-27 00:00:00 = UTC 15:00:00. 서버 시계(UTC)로는 아직 26일이지만 한국 날짜로 바뀌었다
		Instant midnight = Instant.parse("2026-11-26T15:00:00Z");
		SendEmailVerificationService service = serviceAt(midnight, 654_321);
		when(loadPort.load(EMAIL, VerificationPurpose.SIGNUP)).thenReturn(Optional.of(
				storedToday("123456", midnight.minusSeconds(120), nov26, EmailVerification.MAX_SENDS_PER_DAY)));
		when(resendPort.resend(any(), any())).thenReturn(true);

		service.send(signup(EMAIL));

		ArgumentCaptor<EmailVerification> fresh = ArgumentCaptor.forClass(EmailVerification.class);
		verify(resendPort).resend(fresh.capture(), any());
		assertThat(fresh.getValue().getSendDate()).isEqualTo(LocalDate.of(2026, 11, 27));
		assertThat(fresh.getValue().getSendCount()).isEqualTo(1);
	}

	private static SendEmailVerificationCommand passwordReset(String email) {
		return new SendEmailVerificationCommand(email, "PASSWORD_RESET", UA);
	}

	private static Member member(String passwordHash) {
		return Member.restore(3L, EMAIL, passwordHash, "보호자", "0001", MemberRole.USER, NOW.minusSeconds(86_400), null,
				MemberStatus.ACTIVE, null, 1);
	}

	private void savesWithId() {
		when(savePort.save(any())).thenAnswer(call -> {
			EmailVerification v = call.getArgument(0);
			return EmailVerification.restore(1L, v.getEmail(), v.getPurpose(), v.getCodeHash(), v.getSendId(),
					v.getFailedAttempts(), v.getCodeExpiresAt(), v.getSentAt(), null, null, null, v.getSendDate(),
					v.getSendCount());
		});
	}

	private static void assertSameResetResult(SendEmailVerificationResult result) {
		assertThat(result.email()).isEqualTo(EMAIL);
		assertThat(result.expiresAt()).isEqualTo(NOW.plus(EmailVerification.CODE_VALID_FOR));
		assertThat(result.retryAfter()).isEqualTo(NOW.plus(EmailVerification.RESEND_AFTER));
		assertThat(result.expiresInSeconds()).isEqualTo(300);
		assertThat(result.retryAfterSeconds()).isEqualTo(60);
	}

	@Test
	@DisplayName("#280-S3 비밀번호가 있는 회원이면 PASSWORD_RESET 줄을 저장하고 요청 시각·기기와 함께 메일을 보낸다. 가입 여부 409는 없다")
	void passwordResetForMemberWithPassword() {
		SendEmailVerificationService service = service(123_456);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());
		savesWithId();

		assertSameResetResult(service.send(passwordReset(" A@Test.com ")));

		ArgumentCaptor<EmailVerification> saved = ArgumentCaptor.forClass(EmailVerification.class);
		verify(savePort).save(saved.capture());
		assertThat(saved.getValue().getPurpose()).isEqualTo(VerificationPurpose.PASSWORD_RESET);
		verify(mailPort).send(EMAIL, VerificationPurpose.PASSWORD_RESET, "123456",
				NOW.plus(EmailVerification.CODE_VALID_FOR), ORIGIN);
		verifyNoInteractions(members);
	}

	@Test
	@DisplayName("#280-S4 소셜로만 가입해 비밀번호가 없는 회원이면 SET_PASSWORD 줄과 메일이다")
	void passwordResetForSocialOnlyMember() {
		SendEmailVerificationService service = service(123_456);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member(null)));
		when(loadPort.load(EMAIL, VerificationPurpose.SET_PASSWORD)).thenReturn(Optional.empty());
		savesWithId();

		assertSameResetResult(service.send(passwordReset(EMAIL)));

		verify(loadPort).load(EMAIL, VerificationPurpose.SET_PASSWORD);
		verify(mailPort).send(eq(EMAIL), eq(VerificationPurpose.SET_PASSWORD), eq("123456"), any(), any());
	}

	@Test
	@DisplayName("#280-S5 가입되지 않은 이메일이면 같은 응답이고 줄도 메일도 없다")
	void passwordResetForStranger() {
		SendEmailVerificationService service = service(123_456);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.empty());

		assertSameResetResult(service.send(passwordReset(EMAIL)));

		verifyNoInteractions(loadPort, savePort, resendPort, releasePort, mailPort, members);
	}

	@Test
	@DisplayName("#280-S6 60초 안이거나 오늘 5번 보냈으면 409가 아니라 같은 응답이고, 번호를 바꾸지도 메일을 보내지도 않는다")
	void passwordResetWithinIntervalOrLimit() {
		SendEmailVerificationService service = service(654_321);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		EmailVerification recent = EmailVerification.restore(7L, EMAIL, VerificationPurpose.PASSWORD_RESET,
				codes.hash("123456"), "send-old", 0, NOW.plusSeconds(290), NOW.minusSeconds(10), null, null, null, TODAY, 1);
		EmailVerification fifth = EmailVerification.restore(7L, EMAIL, VerificationPurpose.PASSWORD_RESET,
				codes.hash("123456"), "send-old", 0, NOW.plusSeconds(180), NOW.minusSeconds(120), null, null, null, TODAY,
				EmailVerification.MAX_SENDS_PER_DAY);
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.of(recent), Optional.of(fifth));

		assertSameResetResult(service.send(passwordReset(EMAIL)));
		assertSameResetResult(service.send(passwordReset(EMAIL)));

		verify(resendPort, never()).resend(any(), any());
		verify(savePort, never()).save(any());
		verifyNoInteractions(mailPort);
	}

	@Test
	@DisplayName("#280-S7 응답은 뒤에서 할 일을 맡기기만 하고 돌아온다. 회원 찾기와 메일은 맡긴 일이 실행될 때 한다")
	void passwordResetRunsInBackground() {
		backgroundTasks = queued::add;
		SendEmailVerificationService service = service(123_456);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());
		savesWithId();

		assertSameResetResult(service.send(passwordReset(EMAIL)));
		assertThat(queued).hasSize(1);
		verifyNoInteractions(loadMemberPort, loadPort, savePort, mailPort);

		queued.get(0).run();
		verify(mailPort).send(eq(EMAIL), eq(VerificationPurpose.PASSWORD_RESET), eq("123456"), any(), any());
	}

	@Test
	@DisplayName("#280-S8 뒤에서 보낸 메일이 실패하면 예외를 밖으로 던지지 않고 그 발송을 풀어 준다")
	void passwordResetMailFailureReleases() {
		SendEmailVerificationService service = service(123_456);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());
		savesWithId();
		doThrow(new VerificationMailUnavailableException(new RuntimeException("smtp")))
				.when(mailPort).send(anyString(), any(), anyString(), any(), any());

		assertSameResetResult(service.send(passwordReset(EMAIL)));

		ArgumentCaptor<EmailVerification> saved = ArgumentCaptor.forClass(EmailVerification.class);
		verify(savePort).save(saved.capture());
		verify(releasePort).release(eq(1L), eq(saved.getValue().getSendId()), eq(NOW));
	}

	@Test
	@DisplayName("#280-R6 동시에 온 처음 보내기 중 다른 쪽이 먼저 저장했으면 조용히 끝난다")
	void passwordResetLosesFirstSaveRace() {
		SendEmailVerificationService service = service(123_456);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());
		when(savePort.save(any())).thenThrow(new EmailVerificationConflictException());

		assertSameResetResult(service.send(passwordReset(EMAIL)));

		verifyNoInteractions(mailPort);
	}

	@Test
	@DisplayName("#280 Q3 맡긴 일이 줄에서 6분 기다렸다 실행되면 번호 만료는 실행 시각 기준이고, 메일의 요청 시각은 요청을 받은 시각이다 (고침 #280: 리뷰)")
	void passwordResetUsesRunTimeForCode() {
		MovingClock clock = new MovingClock(NOW);
		backgroundTasks = queued::add;
		codes = new VerificationCodes("test-secret", scripted(123_456));
		SendEmailVerificationService service = new SendEmailVerificationService(members, loadPort, savePort, resendPort,
				releasePort, mailPort, loadMemberPort, backgroundTasks, codes, clock);
		when(loadMemberPort.loadByEmail(EMAIL)).thenReturn(Optional.of(member("bcrypt-hash")));
		when(loadPort.load(EMAIL, VerificationPurpose.PASSWORD_RESET)).thenReturn(Optional.empty());
		savesWithId();

		assertSameResetResult(service.send(passwordReset(EMAIL)));
		Instant runAt = NOW.plus(Duration.ofMinutes(6));
		clock.advance(Duration.ofMinutes(6));
		queued.get(0).run();

		ArgumentCaptor<EmailVerification> saved = ArgumentCaptor.forClass(EmailVerification.class);
		verify(savePort).save(saved.capture());
		assertThat(saved.getValue().getSentAt()).isEqualTo(runAt);
		assertThat(saved.getValue().getCodeExpiresAt()).isEqualTo(runAt.plus(EmailVerification.CODE_VALID_FOR));
		verify(mailPort).send(EMAIL, VerificationPurpose.PASSWORD_RESET, "123456",
				runAt.plus(EmailVerification.CODE_VALID_FOR), new MailRequestOrigin(NOW, UA));
	}
}
