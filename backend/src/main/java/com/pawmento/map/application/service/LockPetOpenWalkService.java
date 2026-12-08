package com.pawmento.map.application.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.port.in.LockPetOpenWalkUseCase;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.LockPetWalksPort;
import com.pawmento.map.domain.Walk;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class LockPetOpenWalkService implements LockPetOpenWalkUseCase {

	private final LockPetWalksPort lockPetWalksPort;
	private final LoadWalkPort loadWalkPort;
	private final Clock clock;

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean lockAndHasOpenWalk(Long petId) {
		// 산책 시작과 같은 잠금이다. 잠근 뒤에 보므로, 먼저 커밋된 산책 시작을 놓치지 않고 이 트랜잭션이 끝날 때까지 새 산책도 생기지 않는다 (#979-S6)
		lockPetWalksPort.lock(petId);
		// 산책 시작을 막는 기준과 같다. 일시정지한 산책은 포함하고, 마지막 활동 뒤 10분이 지나 중단된 산책은 뺀다 (#979-S5)
		return loadWalkPort.existsOpenWalkActiveSince(petId, clock.instant().minus(Walk.INTERRUPTED_AFTER));
	}

}
