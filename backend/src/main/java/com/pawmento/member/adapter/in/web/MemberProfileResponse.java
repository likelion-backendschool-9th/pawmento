package com.pawmento.member.adapter.in.web;

import com.pawmento.global.web.ApiPaths;
import com.pawmento.member.application.port.in.FeedProfileResult;
import com.pawmento.member.application.port.in.MemberProfileResult;

// 다른 회원에게 보여 주는 공개 정보. 이메일·역할은 넣지 않는다 (#361-S1).
// 피드 프로필의 소개와 사진 주소를 함께 준다. 사진이 없으면 주소는 null이다.
// 주소 끝의 v는 사진 id라, 사진을 바꾸면 주소가 바뀌어 예전 사진을 다시 쓰지 않는다 (#1096)
record MemberProfileResponse(Long memberId, String nickname, String tag, String bio, String avatarUrl,
		String coverUrl) {

	static MemberProfileResponse from(MemberProfileResult result, FeedProfileResult feed) {
		return new MemberProfileResponse(result.memberId(), result.nickname(), result.tag(), feed.bio(),
				photoUrl(result.memberId(), "avatar", feed.avatarAssetId()),
				photoUrl(result.memberId(), "cover", feed.coverAssetId()));
	}

	private static String photoUrl(Long memberId, String kind, Long assetId) {
		return assetId == null ? null
				: ApiPaths.V1 + "/members/" + memberId + "/profile-photos/" + kind + "?v=" + assetId;
	}
}
