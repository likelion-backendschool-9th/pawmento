package com.pawmento.report.application.port.out;

import com.pawmento.report.domain.TargetType;

public interface HideReportTargetPort {

	/**
	 * 신고를 처리(RESOLVED)할 때 같은 트랜잭션에서 대상을 숨긴다. 공개 대상만 숨기고 이미 숨겼거나 지웠거나 없는 대상은 그대로 두는
	 * 판단은 대상 도메인이 한다. 공개 대상의 버전이 expectedVersion과 다르면 409로 바뀌는 예외를 던진다 (#92 Q3·Q5)
	 */
	void hide(TargetType type, Long targetId, Long expectedVersion);

}
