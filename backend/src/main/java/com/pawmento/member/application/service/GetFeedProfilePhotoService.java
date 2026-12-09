package com.pawmento.member.application.service;

import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.FeedProfilePhotoNotFoundException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.FeedProfilePhotoKind;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoQuery;
import com.pawmento.member.application.port.in.GetFeedProfilePhotoUseCase;
import com.pawmento.member.application.port.out.FeedProfileMediaPort;
import com.pawmento.member.application.port.out.FeedProfilePort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.FeedProfile;

import lombok.RequiredArgsConstructor;

// 피드의 프로필·커버 사진을 내준다. 탈퇴 대기 회원은 피드처럼 404다 (#1096, #361-S2)
@Service
@RequiredArgsConstructor
public class GetFeedProfilePhotoService implements GetFeedProfilePhotoUseCase {

	private final LoadMemberPort loadMemberPort;

	private final FeedProfilePort profiles;

	private final FeedProfileMediaPort media;

	@Override
	@Transactional(readOnly = true)
	public Map<Long, String> listAvatarUrls(Collection<Long> memberIds) {
		if (memberIds.isEmpty()) {
			return Map.of();
		}
		return profiles.loadVisibleAvatars(memberIds).stream()
				.collect(Collectors.toMap(FeedProfile::memberId,
						profile -> FeedProfilePhotoKind.AVATAR.url(profile.memberId(), profile.avatarAssetId())));
	}

	@Override
	@Transactional(readOnly = true)
	public Photo get(GetFeedProfilePhotoQuery query) {
		loadMemberPort.loadById(query.memberId())
				.filter(member -> !member.isWithdrawn())
				.orElseThrow(MemberNotFoundException::new);
		FeedProfile profile = profiles.load(query.memberId()).orElseThrow(FeedProfilePhotoNotFoundException::new);
		Long assetId = query.kind().assetIdIn(profile);
		if (assetId == null) {
			throw new FeedProfilePhotoNotFoundException();
		}
		return media.getFile(assetId, query.thumbnail());
	}
}
