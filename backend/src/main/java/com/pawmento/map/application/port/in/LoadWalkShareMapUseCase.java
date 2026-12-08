package com.pawmento.map.application.port.in;

import java.util.Optional;

import com.pawmento.map.domain.ShareMapFrame;

// 산책 공유 카드의 지도 바탕을 돌려준다 (#979-R5). 산책을 만든 회원만 받는다
public interface LoadWalkShareMapUseCase {

	record WalkShareMap(byte[] image, ShareMapFrame frame) {}

	// 좌표가 없거나 지도를 받지 못하면 빈 값이다
	Optional<WalkShareMap> load(Long memberId, Long walkId);

}
