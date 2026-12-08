package com.pawmento.map.application.port.in;

import java.util.Optional;

// 산책 공유 카드의 지도 바탕을 돌려준다 (#979-R5). 산책을 만든 회원만 받는다
public interface LoadWalkShareMapUseCase {

	// 지도 중심·확대 단계·이미지 크기를 함께 보내 화면이 같은 값으로 경로를 겹친다
	record WalkShareMap(byte[] image, double latitude, double longitude, int level, int width, int height, int scale) {}

	// 좌표가 없거나 지도를 받지 못하면 빈 값이다. large면 지도를 키운 카드(848×560)의 크기로, 아니면 이전 카드(848×334)의 크기로 받는다 (#1007-S21)
	Optional<WalkShareMap> load(Long memberId, Long walkId, boolean large);

}
