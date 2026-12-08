package com.pawmento.map.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.exception.WalkNotFoundException;
import com.pawmento.map.application.port.in.AddWalkPointsCommand;
import com.pawmento.map.application.port.in.AddWalkPointsUseCase;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.LoadWalkPointsPort;
import com.pawmento.map.application.port.out.LockPetWalksPort;
import com.pawmento.map.application.port.out.RequireLocationConsentPort;
import com.pawmento.map.application.port.out.RecordLocationUsagePort;
import com.pawmento.map.application.port.out.SaveWalkPointsPort;
import com.pawmento.map.application.port.out.SaveWalkPort;
import com.pawmento.map.application.port.out.VerifyPetAccessPort;
import com.pawmento.map.application.port.out.WalkOwnership;
import com.pawmento.map.domain.Walk;
import com.pawmento.map.domain.WalkPoint;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class AddWalkPointsService implements AddWalkPointsUseCase {

	private final LoadWalkPort loadWalkPort;
	private final RequireLocationConsentPort requireLocationConsentPort;
	private final RecordLocationUsagePort recordLocationUsagePort;
	private final LockPetWalksPort lockPetWalksPort;
	private final LoadWalkPointsPort loadWalkPointsPort;
	private final SaveWalkPointsPort saveWalkPointsPort;
	private final SaveWalkPort saveWalkPort;
	private final VerifyPetAccessPort verifyPetAccessPort;
	private final Clock clock;

	/**
	 * 순서가 중요하다. 한도를 넘는 요청은 예외로 트랜잭션을 되돌려 이미 넣은 좌표까지 없어지게 한다.
	 * 1) 산책의 반려동물과 소유자만 잠그지 않고 읽어 소유자를 확인한다(남의 산책으로 다른 반려동물의 잠금을 잡지 못하게 한다).
	 *    상태는 읽지 않는다. 잠그기 전에 읽은 상태가 남아 잠근 뒤의 상태를 덮는 일이 없도록, 상태는 잠근 뒤에 처음 읽는다
	 * 1-1) 위치정보 동의를 확인한다(#506-S15). 회원 행을 공유 잠금으로 잡아, 좌표가 커밋될 때까지 철회가 기다린다.
	 *    회원 → 반려동물 → 산책 행 순서라 철회(회원)·하드 삭제(회원 → 산책 행)와 잠금 순서가 엇갈리지 않는다
	 * 2) 반려동물 잠금 → 산책 행 잠금 순서로 잠근다. 반려동물 잠금은 산책 시작과 같은 것이라, 활동 시각을 갱신하는 요청과
	 *    "진행 중인 산책이 있는가"를 보는 시작 요청이 겹쳐도 같은 반려동물의 진행 중인 산책이 둘이 되지 않는다.
	 *    반려동물 잠금을 먼저 잡는 순서를 지켜야 교착이 없다(끝내기는 산책 행 잠금만 잡는다)
	 * 3) 잠금을 얻은 뒤의 시각으로 묶음 크기·상태를 본다 4) 좌표를 도메인 값으로 바꾸며 범위를 검사한다
	 * 5) 새로 쌓인 개수로 한도를 본다 6) 통과했을 때만 마지막 활동 시각을 갱신해 저장한다
	 */
	@Override
	@Transactional
	public void add(AddWalkPointsCommand command) {
		// 상태는 읽지 않고 반려동물과 소유자만 읽는다. 잠그기 전에 읽은 상태로 판단하거나 저장하지 않기 위해서다
		WalkOwnership ownership = loadWalkPort.loadOwnership(command.walkId()).orElseThrow(WalkNotFoundException::new);
		Walk.requireOwner(ownership.createdBy(), command.memberId());
		requireLocationConsentPort.requireConsent(command.memberId());
		lockPetWalksPort.lock(ownership.petId());
		// 기억의 정원으로 바뀌기 전에 열린 채로 남은 산책에는 좌표를 더 쌓지 않는다. 끝내기는 막지 않는다 (#979-S7)
		verifyPetAccessPort.requireWalkable(ownership.petId());
		Walk walk = loadWalkPort.loadByIdForUpdate(command.walkId()).orElseThrow(WalkNotFoundException::new);
		// 잠금을 기다린 시간까지 반영하려고 잠금을 얻은 뒤에 읽는다.
		// DB가 마이크로초까지 저장하므로 처음부터 맞춘다. 같은 좌표를 다시 보내도 같은 값으로 비교된다
		Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
		walk.requireAcceptingPoints(command.memberId(), now, command.points().size(), command.drainPaused());

		List<WalkPoint> points = command.points()
			.stream()
			.filter(point -> !walk.recordedWhilePaused(point.recordedAt().truncatedTo(ChronoUnit.MICROS)))
			.map(point -> WalkPoint.of(walk.getId(), point.latitude(), point.longitude(),
					point.recordedAt().truncatedTo(ChronoUnit.MICROS), point.breakBefore()))
			.toList();
		if (points.isEmpty()) return;
		long before = loadWalkPointsPort.countByWalkId(walk.getId());
		int inserted = saveWalkPointsPort.insertIfAbsent(points);
		walk.requireCapacity(before, inserted);

		if (walk.getPausedAt() == null) {
			walk.markPointsReceived(now);
			saveWalkPort.save(walk);
		}
		// 좌표를 받아 저장한 뒤 같은 트랜잭션에서 확인자료를 남긴다. 같은 날이면 산책 시작 때의 한 줄로 묶인다 (#510-S1)
		recordLocationUsagePort.recordWalk(command.memberId());
	}

}
