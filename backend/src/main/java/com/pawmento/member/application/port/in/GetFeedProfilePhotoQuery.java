package com.pawmento.member.application.port.in;

// kind는 "avatar"(프로필 사진) 또는 "cover"(커버 사진)다 (#1096)
public record GetFeedProfilePhotoQuery(Long memberId, String kind, boolean thumbnail) {
}
