package com.pawmento.member.application.port.in;

import com.pawmento.global.web.ApiPaths;
import com.pawmento.member.domain.FeedProfile;

// 피드 프로필의 사진 자리: 프로필 사진(avatar)과 커버 사진(cover) (#1096)
public enum FeedProfilePhotoKind {
	AVATAR("avatar"),
	COVER("cover");

	private final String path;

	FeedProfilePhotoKind(String path) {
		this.path = path;
	}

	// 사진 주소에 쓰는 이름
	public String path() {
		return path;
	}

	// 사진을 교체하면 주소도 바뀌도록 사진 ID를 붙인다 (#1096).
	public String url(Long memberId, Long assetId) {
		return assetId == null ? null
				: ApiPaths.V1 + "/members/" + memberId + "/profile-photos/" + path + "?v=" + assetId;
	}

	public static FeedProfilePhotoKind fromPath(String path) {
		for (FeedProfilePhotoKind kind : values()) {
			if (kind.path.equals(path)) {
				return kind;
			}
		}
		throw new IllegalArgumentException("Unknown feed profile photo kind: " + path);
	}

	// 이 자리에 걸린 사진 id. 없으면 null이다
	public Long assetIdIn(FeedProfile profile) {
		return switch (this) {
			case AVATAR -> profile.avatarAssetId();
			case COVER -> profile.coverAssetId();
		};
	}
}
