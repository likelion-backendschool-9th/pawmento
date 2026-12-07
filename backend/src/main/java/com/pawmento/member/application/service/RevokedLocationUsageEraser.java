package com.pawmento.member.application.service;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;

import lombok.RequiredArgsConstructor;

// 철회 작업의 확인자료 삭제. 회원 행을 공유 잠금하고 작업이 아직 PROCESSING인지 본 뒤 같은 트랜잭션에서 지운다.
// 재동의는 회원 행을 배타 잠금하므로 삭제가 커밋될 때까지 기다리고, 다른 처리기가 작업을 끝내고 회원이 재동의한 뒤에는
// 늦게 돈 처리기가 재동의 뒤 남은 확인자료를 지우지 않는다. 다이어리·사진 파기의 LocationRevocationGuard와 같은 확인이다 (#597-S5)
@Component
@RequiredArgsConstructor
public class RevokedLocationUsageEraser {

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	private final DeleteLocationUsagePort deleteLocationUsagePort;

	// 지웠으면 true, 작업이 이미 끝났거나 다른 회원의 작업이면 지우지 않고 false
	@Transactional
	public boolean eraseIfProcessing(Long memberId, Long revocationId) {
		if (!loadLocationRevocationPort.lockStillProcessing(memberId, revocationId)) {
			return false;
		}
		deleteLocationUsagePort.deleteOf(memberId);
		return true;
	}
}
