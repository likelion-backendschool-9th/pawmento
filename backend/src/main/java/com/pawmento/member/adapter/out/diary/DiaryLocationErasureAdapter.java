package com.pawmento.member.adapter.out.diary;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.EraseRevokedDiaryLocationsPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.member.application.port.out.LocationRevocationGuard;

import lombok.RequiredArgsConstructor;

// 철회한 회원이 쓴 모든 다이어리의 위치를 작성자 기준으로 지운다. 가족 접근 목록으로 범위를 줄이지 않아 나간 가족의
// 반려동물 다이어리도 든다 (#597-S1·S2, #775)
@Component
@RequiredArgsConstructor
class DiaryLocationErasureAdapter implements EraseRevokedDiaryLocationsPort {

	private final RevokedDiaryLocationEraser revokedDiaryLocationEraser;

	@Override
	public LocationErasureProgress eraseWrittenBy(Long memberId, LocationRevocationGuard guard) {
		return revokedDiaryLocationEraser.eraseAll(memberId, null, guard) ? LocationErasureProgress.DONE
				: LocationErasureProgress.PENDING;
	}
}
