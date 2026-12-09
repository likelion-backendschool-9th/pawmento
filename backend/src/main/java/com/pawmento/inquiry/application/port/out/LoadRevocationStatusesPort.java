package com.pawmento.inquiry.application.port.out;

import java.util.Collection;
import java.util.Map;

// 저장 위치 삭제 작업의 지금 상태(PROCESSING·COMPLETED). member에 없는 작업은 맵에 없다 (#1019-R1)
public interface LoadRevocationStatusesPort {
	Map<Long, String> load(Collection<Long> revocationIds);
}
