package com.pawmento.report.application.port.out;

import java.util.Map;
import java.util.Set;

import com.pawmento.report.domain.TargetType;

// 대상 id들로 대상 도메인을 한 번에 조회한다. 찾지 못한 id는 결과에 없다
public interface FindTargetStatesPort {

	Map<Long, Target> find(TargetType type, Set<Long> targetIds);

	// 관리자 상세의 targetVersion이 version이다. 목록은 상태만 쓴다
	record Target(TargetState state, Long version) {
	}

	enum TargetState {
		VISIBLE, HIDDEN, DELETED
	}

}
