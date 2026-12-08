package com.pawmento.map.application.service;

import java.time.Clock;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.exception.WalkNotFoundException;
import com.pawmento.map.application.port.in.DeleteWalkCommand;
import com.pawmento.map.application.port.in.DeleteWalkUseCase;
import com.pawmento.map.application.port.out.DeleteWalksPort;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.domain.Walk;
import com.pawmento.map.domain.WalkStatus;
import com.pawmento.map.domain.exception.WalkInProgressException;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class DeleteWalkService implements DeleteWalkUseCase {

	private final LoadWalkPort loadWalkPort;
	private final DeleteWalksPort deleteWalksPort;
	private final Clock clock;

	@Override
	@Transactional
	public void delete(DeleteWalkCommand command) {
		// 산책 행을 잠그고 읽는다. 좌표·활동 저장도 이 행을 잠그므로, 지우는 동안 새 좌표가 끼어들지 않는다
		Walk walk = loadWalkPort.loadByIdForUpdate(command.walkId()).orElseThrow(WalkNotFoundException::new);
		walk.requireOwner(command.memberId());
		// 진행 중인 산책은 화면이 아직 좌표를 보내고 있을 수 있어 먼저 끝내게 한다(#967-S10)
		if (walk.status(clock.instant()) == WalkStatus.IN_PROGRESS) {
			throw new WalkInProgressException();
		}
		deleteWalksPort.deleteById(walk.getId());
	}

}
