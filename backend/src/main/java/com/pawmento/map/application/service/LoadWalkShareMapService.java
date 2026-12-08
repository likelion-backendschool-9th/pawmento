package com.pawmento.map.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.map.application.exception.WalkNotFoundException;
import com.pawmento.map.application.port.in.LoadWalkShareMapUseCase;
import com.pawmento.map.application.port.out.HasLocationConsentPort;
import com.pawmento.map.application.port.out.LoadStaticMapPort;
import com.pawmento.map.application.port.out.LoadWalkPointsPort;
import com.pawmento.map.application.port.out.LoadWalkPort;
import com.pawmento.map.application.port.out.LockMemberLocationPort;
import com.pawmento.map.application.port.out.WalkActivityStore;
import com.pawmento.map.domain.ShareMapFrame;
import com.pawmento.map.domain.ShareMapFrame.Coordinate;
import com.pawmento.map.domain.Walk;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class LoadWalkShareMapService implements LoadWalkShareMapUseCase {

	private final LoadWalkPort walks;
	private final LoadWalkPointsPort points;
	private final WalkActivityStore activities;
	private final LoadStaticMapPort staticMap;
	private final HasLocationConsentPort locationConsent;
	private final LockMemberLocationPort memberGate;

	// 외부 지도 호출을 DB 트랜잭션 안에 두지 않는다. 좌표는 각 포트가 짧게 읽는다
	@Override
	@Transactional(propagation = Propagation.NEVER)
	public Optional<WalkShareMap> load(Long memberId, Long walkId, boolean large) {
		var ownership = walks.loadOwnership(walkId).orElseThrow(WalkNotFoundException::new);
		Walk.requireOwner(ownership.createdBy(), memberId);
		// 동의 확인부터 외부 전송까지 회원 위치 게이트 안에서 한다. 전체 철회는 이 전송이 끝난 뒤 수락되고,
		// 철회가 먼저 수락됐으면 게이트 안 동의 확인에서 걸러 네이버 요청 0회다 (#597 경합 7, #979 리뷰)
		return memberGate.execute(memberId, () -> loadWithConsent(memberId, walkId, large));
	}

	private Optional<WalkShareMap> loadWithConsent(Long memberId, Long walkId, boolean large) {
		// 위치 동의를 철회했으면 저장된 산책 위치를 외부 지도에 보내지 않는다. 화면은 지도 없는 카드로 공유한다
		if (!locationConsent.hasConsent(memberId)) return Optional.empty();
		List<Coordinate> coordinates = new ArrayList<>();
		points.loadByWalkId(walkId).forEach(p -> coordinates.add(new Coordinate(p.getLatitude(), p.getLongitude())));
		if (coordinates.isEmpty()) return Optional.empty();
		// 사진 위치도 칸 안에 들어오게 함께 맞춘다. 화면도 경로와 사진을 함께 그린다
		activities.listActivities(walkId).forEach(a -> coordinates.add(new Coordinate(a.latitude(), a.longitude())));
		// 범위 계산·이미지·X-Map-Size가 같은 높이를 쓴다. 크기를 묻지 않는 이전 화면은 이전 칸 크기를 받는다 (#1007-S21)
		ShareMapFrame frame = ShareMapFrame.fit(coordinates, large ? ShareMapFrame.LARGE_HEIGHT : ShareMapFrame.HEIGHT);
		return staticMap.load(frame).map(image -> new WalkShareMap(image, frame.latitude(), frame.longitude(),
				frame.level(), ShareMapFrame.WIDTH, frame.height(), ShareMapFrame.SCALE));
	}

}
