package com.pawmento.map.application.port.out;

import java.util.Optional;

import com.pawmento.map.domain.ShareMapFrame;

public interface LoadStaticMapPort {

	/**
	 * 중심·확대 단계의 지도 이미지(PNG)를 받는다. 키가 없거나 외부 호출이 실패하면 빈 값을 돌려준다.
	 * 화면은 빈 값이면 지도 없이 경로만 그린 카드로 공유한다 (#979-S13)
	 */
	Optional<byte[]> load(ShareMapFrame frame);

}
