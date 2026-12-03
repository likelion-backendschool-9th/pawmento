package com.pawmento.report.application.port.out;

import java.util.List;
import java.util.Optional;

import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

// 없는 대상과 지운 대상은 빈 결과다. 첨부 없는 대상은 빈 목록을 돌려준다
public interface LoadReportTargetPort {

	Optional<List<Long>> loadAttachmentIds(TargetType type, Long targetId);

	Optional<ReportTarget> load(TargetType type, Long targetId);

}
