package com.pawmento.member.adapter.out.media;

import org.springframework.stereotype.Component;

import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase;
import com.pawmento.member.application.port.out.LoadMediaUpperAssetIdPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class MediaUpperAssetIdAdapter implements LoadMediaUpperAssetIdPort {

	private final ListMediaLocationErasureTargetsUseCase mediaErasureTargets;

	@Override
	public long upperAssetId(Long memberId) {
		return mediaErasureTargets.upperAssetId(memberId);
	}
}
