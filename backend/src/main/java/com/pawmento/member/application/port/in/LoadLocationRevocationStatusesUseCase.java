package com.pawmento.member.application.port.in;

import java.util.Collection;
import java.util.Map;

import com.pawmento.member.domain.LocationRevocationStatus;

// 다른 도메인이 저장해 둔 철회 작업 ID로 그 작업의 지금 상태를 읽는다. 여러 ID를 받을 수 있지만,
// 지금은 관리자 문의 상세·답변이 그 문의의 작업 ID 하나로 부른다 (#1019-R1)
public interface LoadLocationRevocationStatusesUseCase {

	// 받은 ID 중 있는 작업만 담는다. 없는 ID는 맵에 넣지 않는다
	Map<Long, LocationRevocationStatus> statuses(Collection<Long> revocationIds);
}
