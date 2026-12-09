package com.pawmento.member.application.port.in;

// 피드 프로필의 소개와 사진 id. 사진이 없으면 null이다 (#1096)
public record FeedProfileResult(String bio, Long avatarAssetId, Long coverAssetId) {
}
