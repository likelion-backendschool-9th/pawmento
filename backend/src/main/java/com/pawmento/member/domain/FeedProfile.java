package com.pawmento.member.domain;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import com.pawmento.member.domain.exception.InvalidFeedProfileException;

// 피드에 보이는 회원 프로필: 소개 글과 프로필·커버 사진 (#1096).
// 사진은 media의 회원 프로필 사진(MEMBER_PROFILE) 자산 id만 가리킨다. 없으면 null이다
public record FeedProfile(Long memberId, String bio, Long avatarAssetId, Long coverAssetId) {

	public static final int BIO_MAX_LENGTH = 160;

	public static FeedProfile empty(Long memberId) {
		return new FeedProfile(memberId, "", null, null);
	}

	// 소개는 앞뒤 공백을 지우고 160자까지 받는다. 비우면 소개가 없는 것이다.
	// 한 사진을 프로필과 커버에 같이 쓰지 않는다. 사진 하나는 한 자리만 가리켜야 참조 수가 맞는다
	public static FeedProfile of(Long memberId, String bio, Long avatarAssetId, Long coverAssetId) {
		String trimmed = bio == null ? "" : bio.strip();
		if (trimmed.codePointCount(0, trimmed.length()) > BIO_MAX_LENGTH) {
			throw new InvalidFeedProfileException("소개는 160자까지 쓸 수 있어요.");
		}
		if (avatarAssetId != null && avatarAssetId.equals(coverAssetId)) {
			throw new InvalidFeedProfileException("프로필 사진과 커버 사진은 다른 사진으로 골라 주세요.");
		}
		return new FeedProfile(memberId, trimmed, avatarAssetId, coverAssetId);
	}

	// 프로필이 가리키는 사진 id. media 참조 수를 옮길 때 쓴다
	public List<Long> photoIds() {
		return Stream.of(avatarAssetId, coverAssetId).filter(Objects::nonNull).toList();
	}
}
