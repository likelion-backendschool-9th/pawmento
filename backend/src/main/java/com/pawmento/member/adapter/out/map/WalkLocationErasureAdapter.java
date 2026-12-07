package com.pawmento.member.adapter.out.map;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.EraseRevokedWalksPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;

// map이 철회용 산책 파기 입력 포트를 만들면 그것을 부를 자리다. 하드 삭제 전용 PurgeWalksUseCase는 부르지 않는다.
// 연결 전까지 NOT_READY를 돌려줘 철회 작업이 완료되지 않게 한다 (#775, map 담당)
@Component
class WalkLocationErasureAdapter implements EraseRevokedWalksPort {

	@Override
	public LocationErasureProgress eraseWrittenBy(Long memberId) {
		return LocationErasureProgress.NOT_READY;
	}
}
