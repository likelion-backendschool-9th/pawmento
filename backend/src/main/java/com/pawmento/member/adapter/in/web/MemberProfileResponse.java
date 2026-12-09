package com.pawmento.member.adapter.in.web;

import com.pawmento.member.application.port.in.FeedProfileResult;
import com.pawmento.member.application.port.in.MemberProfileResult;
import com.pawmento.member.application.port.in.FeedProfilePhotoKind;

// 다른 회원에게 보여 주는 공개 정보. 이메일·역할은 넣지 않는다 (#361-S1).
// 피드 프로필의 소개와 사진 주소를 함께 준다. 사진이 없으면 주소는 null이다.
// 주소 모양은 FeedProfilePhotoController.url을 따른다 (#1096)
record MemberProfileResponse(Long memberId, String nickname, String tag, String bio, String avatarUrl,
		String coverUrl) {

	static MemberProfileResponse from(MemberProfileResult result, FeedProfileResult feed) {
		return new MemberProfileResponse(result.memberId(), result.nickname(), result.tag(), feed.bio(),
				FeedProfilePhotoController.url(result.memberId(), FeedProfilePhotoKind.AVATAR, feed.avatarAssetId()),
				FeedProfilePhotoController.url(result.memberId(), FeedProfilePhotoKind.COVER, feed.coverAssetId()));
	}
}
