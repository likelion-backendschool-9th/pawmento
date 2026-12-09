package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.HasFeedProfilePhotoUseCase;
import com.pawmento.member.application.port.out.FeedProfilePort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class HasFeedProfilePhotoService implements HasFeedProfilePhotoUseCase {

	private final FeedProfilePort profiles;

	@Override
	@Transactional(readOnly = true)
	public boolean exists(Long assetId) {
		return profiles.countByAssetId(assetId) > 0;
	}

	@Override
	@Transactional(readOnly = true)
	public long countByAssetId(Long assetId) {
		return profiles.countByAssetId(assetId);
	}
}
