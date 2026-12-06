package com.pawmento.map.application.port.out;

import java.util.Collection;

// 위치정보 이용·제공사실 확인자료를 남긴다. 판단과 저장은 member가 하고 지도는 좌표를 넘기지 않는다 (#510-R2)
public interface RecordLocationUsagePort {

	// 산책 시작·좌표 저장과 같은 트랜잭션에서, 위치정보 동의 확인 뒤에 부른다. 같은 날이면 한 줄만 남는다 (#510-S1)
	void recordWalk(Long memberId);

	// 가족에게 보여 준 핀의 주인과 출처. 좌표는 담지 않는다. photo가 true면 사진 촬영 위치, false면 고른 위치다
	record ViewedPin(Long ownerId, boolean photo) {
	}

	// 다른 가족의 핀을 보여 준 사실. 핀 조회 트랜잭션이 끝난 뒤 응답 전에 부르고, 별도 트랜잭션으로 커밋한다 (#510-S6)
	void recordFamilyView(Long viewerId, Collection<ViewedPin> pins);

	// 정보 지도의 "내 위치"로 기기 위치를 쓴 사실. 장소를 읽기 전에 읽기 트랜잭션 밖에서 부르고, 별도 트랜잭션으로 커밋한다 (#510-S5)
	void recordNearMe(Long memberId);
}
