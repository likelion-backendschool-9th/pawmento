package com.pawmento.map.adapter.in.web;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.map.application.port.in.LoadWalkShareMapUseCase;

import lombok.RequiredArgsConstructor;

// 산책 공유 카드의 지도 바탕(#979-R5). 지도 중심·확대 단계는 헤더로 보내고 화면이 같은 값으로 경로를 겹친다.
// 좌표가 없거나 지도를 받지 못하면 204이고, 화면은 지도 없는 카드로 공유한다 (#979-S13)
// size=large를 보낸 화면만 지도를 키운 카드 크기(424×280@2)를 받는다. 크기를 묻지 않는 이전 화면은 이전 크기(424×167@2)다 (#1007-S21)
@RestController
@RequestMapping("/maps/walks/{walkId}/share-map")
@RequiredArgsConstructor
class WalkShareMapController {

	private final LoadWalkShareMapUseCase shareMaps;

	@GetMapping
	ResponseEntity<byte[]> load(@LoginMember Long memberId, @PathVariable Long walkId,
			@RequestParam(name = "size", required = false) String size) {
		return shareMaps.load(memberId, walkId, "large".equals(size))
			.map(map -> ResponseEntity.ok()
				.cacheControl(CacheControl.noStore())
				.contentType(MediaType.IMAGE_PNG)
				.header("X-Map-Center", map.latitude() + "," + map.longitude())
				.header("X-Map-Level", String.valueOf(map.level()))
				.header("X-Map-Size", map.width() + "x" + map.height() + "@" + map.scale())
				.body(map.image()))
			.orElseGet(() -> ResponseEntity.noContent().build());
	}

}
