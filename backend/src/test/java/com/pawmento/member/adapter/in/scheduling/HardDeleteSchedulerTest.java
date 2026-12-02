package com.pawmento.member.adapter.in.scheduling;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.port.in.HardDeleteWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.UnlinkSocialAccountsUseCase;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)에 있다. 스케줄러는 기본으로 꺼져 있어 직접 부른다.
// 삭제 뒤 같은 작업에서 끊는 결과는 HardDeleteWithdrawnMembersTest의 #155-S14 (끊기 부분)이 확인한다 (#436 리뷰)
class HardDeleteSchedulerTest {

	private final HardDeleteWithdrawnMembersUseCase hardDelete = mock(HardDeleteWithdrawnMembersUseCase.class);
	private final UnlinkSocialAccountsUseCase unlink = mock(UnlinkSocialAccountsUseCase.class);
	private final HardDeleteScheduler scheduler = new HardDeleteScheduler(hardDelete, unlink);

	@Test
	@DisplayName("#155-S16 [장애] 회원 삭제 작업이 실패해도 예전에 실패해 남은 연결 끊기는 이어서 한다")
	void unlinksEvenWhenHardDeleteFails() {
		when(hardDelete.deleteExpired()).thenThrow(new IllegalStateException("db down"));

		scheduler.run();

		verify(unlink).unlinkPending();
	}
}
