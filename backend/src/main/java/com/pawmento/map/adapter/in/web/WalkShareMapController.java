package com.pawmento.map.adapter.in.web;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.map.application.port.in.LoadWalkShareMapUseCase;
import com.pawmento.map.domain.ShareMapFrame;

import lombok.RequiredArgsConstructor;

// 산책 공유 카드의 지도 바탕(#979-R5). 지도 중심·확대 단계는 헤더로 보내고 화면이 같은 값으로 경로를 겹친다.
// 좌표가 없거나 지도를 받지 못하면 204이고, 화면은 지도 없는 카드로 공유한다 (#979-S13)
@RestController
@RequestMapping("/maps/walks/{walkId}/share-map")
@RequiredArgsConstructor
class WalkShareMapController {

	private final LoadWalkShareMapUseCase shareMaps;

	@GetMapping
	ResponseEntity<byte[]> load(@LoginMember Long memberId, @PathVariable Long walkId) {
		return shareMaps.load(memberId, walkId)
			.map(map -> ResponseEntity.ok()
				.cacheControl(CacheControl.noStore())
				.contentType(MediaType.IMAGE_PNG)
				.header("X-Map-Center", map.frame().latitude() + "," + map.frame().longitude())
				.header("X-Map-Level", String.valueOf(map.frame().level()))
				.header("X-Map-Size", ShareMapFrame.WIDTH + "x" + ShareMapFrame.HEIGHT + "@" + ShareMapFrame.SCALE)
				.body(map.image()))
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

}
