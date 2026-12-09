package com.pawmento.member.adapter.in.web;

import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

// 사진을 지우려면 그 칸을 null로 보낸다. 소개는 비우면 소개가 없는 것이다 (#1096)
public record UpdateFeedProfileRequest(
		@Size(max = 160, message = "소개는 160자까지 쓸 수 있어요.") String bio,
		@Positive Long avatarAssetId,
		@Positive Long coverAssetId) {
}
