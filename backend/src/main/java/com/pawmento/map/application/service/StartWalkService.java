package com.pawmento.map.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.exception.WalkAlreadyInProgressException;
import com.pawmento.map.application.port.in.StartWalkCommand;
import com.pawmento.map.application.port.in.StartWalkResult;
import com.pawmento.map.application.port.in.StartWalkUseCase;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.LockPetWalksPort;
import com.pawmento.map.application.port.out.RecordLocationUsagePort;
import com.pawmento.map.application.port.out.RequireLocationConsentPort;
import com.pawmento.map.application.port.out.SaveWalkPort;
import com.pawmento.map.application.port.out.VerifyPetAccessPort;
import com.pawmento.map.domain.Walk;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class StartWalkService implements StartWalkUseCase {

	private final VerifyPetAccessPort verifyPetAccessPort;
	private final RequireLocationConsentPort requireLocationConsentPort;
	private final RecordLocationUsagePort recordLocationUsagePort;
	private final LockPetWalksPort lockPetWalksPort;
	private final LoadWalkPort loadWalkPort;
	private final SaveWalkPort saveWalkPort;
	private final Clock clock;

	@Override
	@Transactional
	public StartWalkResult start(StartWalkCommand command) {
		verifyPetAccessPort.requireAccess(command.memberId(), command.petId());
		// 권한을 먼저 본 뒤 위치정보 동의를 확인한다. 회원 행을 잠그므로 반려동물 잠금보다 앞에 둔다(회원 → 반려동물 순서).
		// 이 산책이 커밋될 때까지 철회가 기다린다. 철회가 먼저 커밋됐으면 여기서 403이다 (#506-S15, #597 경합 2)
		requireLocationConsentPort.requireConsent(command.memberId());
		// 같은 반려동물의 산책 시작이 겹쳐도 진행 중인 산책이 둘이 되지 않도록 먼저 잠근다
		lockPetWalksPort.lock(command.petId());
		// 잠근 뒤에 모드를 읽는다. 모드 변경도 같은 잠금을 잡으므로, 먼저 커밋된 기억의 정원 전환을 여기서 본다 (#979-S6, S7)
		verifyPetAccessPort.requireWalkable(command.petId());
		// DB가 마이크로초까지 저장하므로 처음부터 맞춘다. 응답의 시각과 나중에 읽은 시각이 같아진다
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		if (loadWalkPort.existsOpenWalkActiveSince(command.petId(), now.minus(Walk.INTERRUPTED_AFTER))) {
			throw new WalkAlreadyInProgressException();
		}
		Walk walk = Walk.start(command.petId(), command.memberId(), now);
		Long walkId = saveWalkPort.save(walk);
		// 위치정보 동의 확인 뒤, 산책 저장과 같은 트랜잭션에서 확인자료를 남긴다. 저장이 되돌아가면 기록도 없다 (#510-S1)
		recordLocationUsagePort.recordWalk(command.memberId());
		return new StartWalkResult(walkId, walk.getStartedAt(), walk.status(now).name());
	}

}
