package com.pawmento.member.adapter.out.diary;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.EraseRevokedDiaryLocationsPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;

// diary의 ListDiaryLocationErasureTargetsUseCase(작성자 기준)와 EraseDiaryLocationUseCase를 커서로 부를 자리다.
// 연결 전까지 NOT_READY를 돌려줘 철회 작업이 완료되지 않게 한다 (#775, diary 담당)
@Component
class DiaryLocationErasureAdapter implements EraseRevokedDiaryLocationsPort {

	@Override
	public LocationErasureProgress eraseWrittenBy(Long memberId) {
		return LocationErasureProgress.NOT_READY;
	}
}
