package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.port.out.EncryptSocialTokenPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.PendingUnlink;
import com.pawmento.member.application.port.out.SocialUnlinkQueuePort;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort;
import com.pawmento.member.application.port.out.UnlinkSocialAccountPort.UnlinkResult;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)에 있다. 대기열·회원 조회·복호화·제공자 호출은 가짜 포트로 대신한다
class UnlinkSocialAccountsServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-02T19:00:00Z");

	private final SocialUnlinkQueuePort queue = mock(SocialUnlinkQueuePort.class);
	private final LoadMemberPort loadMember = mock(LoadMemberPort.class);
	private final EncryptSocialTokenPort cipher = mock(EncryptSocialTokenPort.class);
	private final UnlinkSocialAccountPort unlink = mock(UnlinkSocialAccountPort.class);
	private final UnlinkSocialAccountsService service = new UnlinkSocialAccountsService(queue, loadMember, cipher,
			unlink);

	private static PendingUnlink kakao(long id, int attempts) {
		return new PendingUnlink(id, AuthProvider.KAKAO, "kakao-" + id, null, attempts);
	}

	private static PendingUnlink google(long id, String encryptedToken) {
		return new PendingUnlink(id, AuthProvider.GOOGLE, "google-" + id, encryptedToken, 0);
	}

	private void noMemberUses(PendingUnlink... pendings) {
		for (PendingUnlink pending : pendings) {
			when(loadMember.loadByProvider(pending.provider(), pending.providerUserId())).thenReturn(Optional.empty());
		}
	}

	@Test
	@DisplayName("#155-S14 카카오는 회원번호로, 구글은 복호화한 토큰으로 끊고 끊은 행을 대기열에서 지운다")
	void unlinksKakaoAndGoogle() {
		PendingUnlink kakao = kakao(1L, 0);
		PendingUnlink google = google(2L, "encrypted");
		when(queue.loadPending()).thenReturn(List.of(kakao, google));
		noMemberUses(kakao, google);
		when(cipher.decrypt("encrypted")).thenReturn(Optional.of("raw-refresh-token"));
		when(unlink.unlink(AuthProvider.KAKAO, "kakao-1", null)).thenReturn(UnlinkResult.UNLINKED);
		when(unlink.unlink(AuthProvider.GOOGLE, "google-2", "raw-refresh-token")).thenReturn(UnlinkResult.UNLINKED);

		int unlinked = service.unlinkPending();

		assertThat(unlinked).isEqualTo(2);
		verify(queue).remove(1L);
		verify(queue).remove(2L);
		verify(queue, never()).recordFailure(any());
	}

	@Test
	@DisplayName("#155-S14 [외부] 키·토큰이 없거나 토큰을 풀지 못해 끊을 수 없으면 다시 해도 같으므로 행을 지우고 끊은 수에는 세지 않는다")
	void skippedIsRemovedWithoutCounting() {
		PendingUnlink google = google(3L, "broken");
		when(queue.loadPending()).thenReturn(List.of(google));
		noMemberUses(google);
		when(cipher.decrypt("broken")).thenReturn(Optional.empty());
		when(unlink.unlink(AuthProvider.GOOGLE, "google-3", null)).thenReturn(UnlinkResult.SKIPPED);

		int unlinked = service.unlinkPending();

		assertThat(unlinked).isZero();
		verify(unlink).unlink(AuthProvider.GOOGLE, "google-3", null);
		verify(queue).remove(3L);
	}

	@Test
	@DisplayName("#155-S16 끊기가 실패하면 시도 1회를 기록하고 행을 남기며, 다음 작업에서 성공하면 그 행을 지운다")
	void failureIsRecordedThenRemovedOnSuccess() {
		PendingUnlink first = kakao(4L, 0);
		when(queue.loadPending()).thenReturn(List.of(first));
		noMemberUses(first);
		when(unlink.unlink(AuthProvider.KAKAO, "kakao-4", null)).thenReturn(UnlinkResult.FAILED);

		assertThat(service.unlinkPending()).isZero();
		verify(queue).recordFailure(4L);
		verify(queue, never()).remove(4L);

		// 다음 날: 시도 1회로 남은 같은 행
		PendingUnlink nextDay = kakao(4L, 1);
		when(queue.loadPending()).thenReturn(List.of(nextDay));
		when(unlink.unlink(AuthProvider.KAKAO, "kakao-4", null)).thenReturn(UnlinkResult.UNLINKED);

		assertThat(service.unlinkPending()).isEqualTo(1);
		verify(queue).remove(4L);
	}

	@Test
	@DisplayName("#155-S16 [외부] 세 번째 실패면 더 시도하지 않고 행을 지운다")
	void thirdFailureGivesUp() {
		PendingUnlink secondFailure = kakao(5L, 1);
		PendingUnlink thirdFailure = kakao(6L, 2);
		when(queue.loadPending()).thenReturn(List.of(secondFailure, thirdFailure));
		noMemberUses(secondFailure, thirdFailure);
		when(unlink.unlink(eq(AuthProvider.KAKAO), any(), any())).thenReturn(UnlinkResult.FAILED);

		service.unlinkPending();

		verify(queue).recordFailure(5L);
		verify(queue, never()).remove(5L);
		verify(queue).remove(6L);
		verify(queue, never()).recordFailure(6L);
	}

	@Test
	@DisplayName("#155-S16 [동시성] 같은 제공자 계정으로 새 회원이 이미 가입했으면 끊기를 부르지 않고 행을 지운다")
	void resignedUpAccountIsNotUnlinked() {
		PendingUnlink pending = kakao(7L, 1);
		when(queue.loadPending()).thenReturn(List.of(pending));
		when(loadMember.loadByProvider(AuthProvider.KAKAO, "kakao-7"))
			.thenReturn(Optional.of(Member.registerSocial("n@example.com", "새 회원", "0001", NOW)));

		int unlinked = service.unlinkPending();

		assertThat(unlinked).isZero();
		verify(unlink, never()).unlink(any(), any(), any());
		verify(queue).remove(7L);
	}

	@Test
	@DisplayName("#155-S16 [장애] 한 행을 처리하다 예외가 나도 그 행은 남겨 두고 다음 행은 계속 끊는다")
	void oneFailureDoesNotStopOthers() {
		PendingUnlink broken = kakao(8L, 0);
		PendingUnlink next = kakao(9L, 0);
		when(queue.loadPending()).thenReturn(List.of(broken, next));
		when(loadMember.loadByProvider(AuthProvider.KAKAO, "kakao-8")).thenThrow(new IllegalStateException("db down"));
		noMemberUses(next);
		when(unlink.unlink(AuthProvider.KAKAO, "kakao-9", null)).thenReturn(UnlinkResult.UNLINKED);

		int unlinked = service.unlinkPending();

		assertThat(unlinked).isEqualTo(1);
		verify(queue, never()).remove(8L);
		verify(queue, never()).recordFailure(8L);
		verify(queue).remove(9L);
	}

	@Test
	@DisplayName("#155-S17 제공자 쪽에서 이미 끊긴 연결은 클라이언트가 끊긴 것으로 알려 주므로 성공으로 세고 행을 지운다")
	void alreadyUnlinkedIsSuccess() {
		PendingUnlink pending = kakao(10L, 0);
		when(queue.loadPending()).thenReturn(List.of(pending));
		noMemberUses(pending);
		// KakaoUnlinkClient가 -101을, GoogleUnlinkClient가 invalid_token을 UNLINKED로 바꾼다
		when(unlink.unlink(AuthProvider.KAKAO, "kakao-10", null)).thenReturn(UnlinkResult.UNLINKED);

		assertThat(service.unlinkPending()).isEqualTo(1);
		verify(queue).remove(10L);
	}
}
