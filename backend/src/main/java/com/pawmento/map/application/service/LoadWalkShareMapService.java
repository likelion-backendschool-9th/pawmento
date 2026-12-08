package com.pawmento.map.application.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.pawmento.map.application.exception.WalkNotFoundException;
import com.pawmento.map.application.port.in.LoadWalkShareMapUseCase;
import com.pawmento.map.application.port.out.HasLocationConsentPort;
import com.pawmento.map.application.port.out.LoadStaticMapPort;
import com.pawmento.map.application.port.out.LoadWalkPointsPort;
import com.pawmento.map.application.port.out.LoadWalkPort;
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

	// 외부 지도 호출을 DB 트랜잭션 안에 두지 않는다. 좌표는 각 포트가 짧게 읽는다
	@Override
	public Optional<WalkShareMap> load(Long memberId, Long walkId) {
		var ownership = walks.loadOwnership(walkId).orElseThrow(WalkNotFoundException::new);
		Walk.requireOwner(ownership.createdBy(), memberId);
		// 위치 동의를 철회했으면 저장된 산책 위치를 외부 지도에 보내지 않는다. 화면은 지도 없는 카드로 공유한다 (#979 리뷰)
		if (!locationConsent.hasConsent(memberId)) return Optional.empty();
		List<Coordinate> coordinates = new ArrayList<>();
		points.loadByWalkId(walkId).forEach(p -> coordinates.add(new Coordinate(p.getLatitude(), p.getLongitude())));
		if (coordinates.isEmpty()) return Optional.empty();
		// 사진 위치도 칸 안에 들어오게 함께 맞춘다. 화면도 경로와 사진을 함께 그린다
		activities.listActivities(walkId).forEach(a -> coordinates.add(new Coordinate(a.latitude(), a.longitude())));
		ShareMapFrame frame = ShareMapFrame.fit(coordinates);
		return staticMap.load(frame).map(image -> new WalkShareMap(image, frame.latitude(), frame.longitude(),
				frame.level(), ShareMapFrame.WIDTH, ShareMapFrame.HEIGHT, ShareMapFrame.SCALE));
	}

}
