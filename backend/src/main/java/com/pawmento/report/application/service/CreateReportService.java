package com.pawmento.report.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.exception.ReportTargetNotFoundException;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.application.port.out.SaveReportPort;
import com.pawmento.report.domain.Report;
import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

// 대상을 한 번 읽어 스냅샷을 만들고 같은 트랜잭션에서 저장한다. 대상 행은 잠그지 않는다.
// 읽은 뒤 작성자가 대상을 고치거나 지워도 읽은 시점의 스냅샷으로 접수한다(#112-S13).
// 신고의 created_at이 스냅샷 캡처 시각이므로, 저장 직전이 아니라 대상을 읽기 직전에 시각을 정한다
@Service
@RequiredArgsConstructor
public class CreateReportService implements CreateReportUseCase {

	private final LoadReportTargetPort loadReportTargetPort;
	private final LoadLatestReportPort loadLatestReportPort;
	private final SaveReportPort saveReportPort;
	private final Clock clock;

	@Override
	@Transactional
	public Long create(CreateReportCommand command) {
		TargetType type = TargetType.from(command.targetType());
		Instant capturedAt = clock.instant();
		// 없는 대상과 지운 대상은 공개 상세와 같이 404다
		ReportTarget target = loadReportTargetPort.load(type, command.targetId())
			.orElseThrow(ReportTargetNotFoundException::new);
		Report report = Report.receive(target, command.memberId(), command.reasonType(), command.reasonDetail());
		// 재신고 판정은 그 회원의 가장 최근 신고만 본다. 기각된 뒤 대상이 고쳐졌을 때만 다시 받는다(#112-S4)
		loadLatestReportPort.findLatest(type, target.id(), command.memberId())
			.filter(previous -> !previous.allowsNewReportOn(target.version()))
			.ifPresent(previous -> {
				throw new DuplicateReportException();
			});
		// 확인과 저장 사이에 같은 요청이 끼어들면 저장소가 PENDING 부분 고유 인덱스로 막는다(#112-S5)
		return saveReportPort.save(report, capturedAt);
	}

}
