package com.pawmento.member.adapter.out.media;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.EraseRevokedPhotoLocationsPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;

// media의 ListMediaLocationErasureTargetsUseCase(상한까지)·EraseMediaLocationUseCase.erase, 그 사진 기준 diary 파기,
// cleanOriginal을 차례로 부를 자리다. 연결 전까지 NOT_READY를 돌려줘 철회 작업이 완료되지 않게 한다 (#775, media 담당)
@Component
class PhotoLocationErasureAdapter implements EraseRevokedPhotoLocationsPort {

	@Override
	public LocationErasureProgress eraseUploadedBy(Long memberId, long upperAssetId) {
		return LocationErasureProgress.NOT_READY;
	}
}
