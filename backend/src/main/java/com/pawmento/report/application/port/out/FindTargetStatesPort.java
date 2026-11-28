package com.pawmento.report.application.port.out;

import java.util.Map;
import java.util.Set;

import com.pawmento.report.domain.TargetType;

// 한 페이지의 대상 id들로 대상 도메인을 한 번에 조회한다. 찾지 못한 id는 결과에 없다
public interface FindTargetStatesPort {

	Map<Long, TargetState> find(TargetType type, Set<Long> targetIds);

	enum TargetState {
		VISIBLE, HIDDEN, DELETED
	}

}
