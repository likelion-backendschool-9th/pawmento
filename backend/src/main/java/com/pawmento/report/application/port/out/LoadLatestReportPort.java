package com.pawmento.report.application.port.out;

import java.util.Optional;

import com.pawmento.report.domain.PreviousReport;
import com.pawmento.report.domain.TargetType;

public interface LoadLatestReportPort {

	// 같은 회원이 같은 대상에 남긴 신고 중 가장 최근(id가 가장 큰) 것
	Optional<PreviousReport> findLatest(TargetType targetType, Long targetId, Long reporterId);

}
