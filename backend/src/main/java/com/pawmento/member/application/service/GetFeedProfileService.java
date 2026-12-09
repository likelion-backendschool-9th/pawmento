package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.FeedProfileResult;
import com.pawmento.member.application.port.in.GetFeedProfileUseCase;
import com.pawmento.member.application.port.out.FeedProfilePort;
import com.pawmento.member.domain.FeedProfile;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GetFeedProfileService implements GetFeedProfileUseCase {

	private final FeedProfilePort profiles;

	@Override
	@Transactional(readOnly = true)
	public FeedProfileResult get(Long memberId) {
		FeedProfile profile = profiles.load(memberId).orElse(FeedProfile.empty(memberId));
		return new FeedProfileResult(profile.bio(), profile.avatarAssetId(), profile.coverAssetId());
	}
}
