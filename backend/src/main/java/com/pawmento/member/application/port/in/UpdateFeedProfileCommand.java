package com.pawmento.member.application.port.in;

// 사진을 지우려면 그 칸을 null로 보낸다 (#1096)
public record UpdateFeedProfileCommand(Long memberId, String bio, Long avatarAssetId, Long coverAssetId) {
}
