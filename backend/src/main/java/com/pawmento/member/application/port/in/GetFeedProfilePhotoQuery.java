package com.pawmento.member.application.port.in;

import com.pawmento.member.domain.FeedProfilePhotoKind;

// 피드 프로필의 프로필 사진 또는 커버 사진 (#1096)
public record GetFeedProfilePhotoQuery(Long memberId, FeedProfilePhotoKind kind, boolean thumbnail) {
}
