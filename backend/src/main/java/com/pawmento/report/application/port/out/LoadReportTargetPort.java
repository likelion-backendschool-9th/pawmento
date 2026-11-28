package com.pawmento.report.application.port.out;

import java.util.Optional;

import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

// 대상 도메인에서 신고 대상을 한 번 읽는다. 없는 대상과 지운 대상은 빈 결과다
public interface LoadReportTargetPort {

	Optional<ReportTarget> load(TargetType type, Long targetId);

}
