package com.pawmento.member.adapter.out.map;

import java.util.List;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.map.application.port.in.EraseRevokedWalksUseCase;
import com.pawmento.member.application.port.out.EraseRevokedWalksPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.member.application.port.out.LocationRevocationGuard;

import lombok.RequiredArgsConstructor;

// map의 철회용 입력 포트로 철회한 회원이 시작한 산책을 id 커서로 끝까지 지운다 (#597-S1·S2, #775).
// 하드 삭제 전용 PurgeWalksUseCase는 부르지 않는다. 산책 하나마다 트랜잭션을 따로 열고 guard를 먼저 확인한다.
// 작업이 이미 끝났으면(다른 처리기가 완료한 뒤 재동의) 더 지우지 않고 PENDING이다. 다시 불려도 이미 지운 산책은 목록에 없다
@Component
@RequiredArgsConstructor
class WalkLocationErasureAdapter implements EraseRevokedWalksPort {

	private static final int PAGE_SIZE = 100;

	private final EraseRevokedWalksUseCase eraseRevokedWalksUseCase;

	private final TransactionTemplate transactionTemplate;

	@Override
	public LocationErasureProgress eraseWrittenBy(Long memberId, LocationRevocationGuard guard) {
		long cursor = 0;
		List<Long> walkIds;
		do {
			walkIds = eraseRevokedWalksUseCase.findWrittenBy(memberId, cursor, PAGE_SIZE);
			for (Long walkId : walkIds) {
				Boolean erased = transactionTemplate.execute(status -> {
					if (!guard.stillProcessing()) {
						return false;
					}
					eraseRevokedWalksUseCase.erase(memberId, walkId);
					return true;
				});
				if (!Boolean.TRUE.equals(erased)) {
					return LocationErasureProgress.PENDING;
				}
				cursor = walkId;
			}
		}
		while (walkIds.size() == PAGE_SIZE);
		return LocationErasureProgress.DONE;
	}
}
