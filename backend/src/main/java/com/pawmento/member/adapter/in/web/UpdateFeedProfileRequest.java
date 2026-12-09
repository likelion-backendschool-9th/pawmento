package com.pawmento.member.adapter.in.web;

import jakarta.validation.constraints.Positive;

// 사진을 지우려면 그 칸을 null로 보낸다. 소개는 비우면 소개가 없는 것이다 (#1096).
// 소개 길이는 FeedProfile.of가 앞뒤 공백을 지운 뒤 글자(코드 포인트)로 센다. 여기서 @Size로 다시 세면
// UTF-16 단위로 세어 이모지 소개가 먼저 400이 되므로 두지 않는다 (#1096 리뷰)
public record UpdateFeedProfileRequest(
		String bio,
		@Positive Long avatarAssetId,
		@Positive Long coverAssetId) {
}
