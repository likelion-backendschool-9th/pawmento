package com.pawmento.report.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.ReportDecisionConflictException;
import com.pawmento.report.application.exception.ReportNotFoundException;
import com.pawmento.report.application.exception.ReportOwnDecisionDeniedException;
import com.pawmento.report.application.port.in.DecideReportCommand;
import com.pawmento.report.application.port.in.DecideReportUseCase;
import com.pawmento.report.application.port.in.GetReportDetailUseCase;
import com.pawmento.report.application.port.in.ReportDetailResult;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.DecideReportPort;
import com.pawmento.report.application.port.out.FindReportDetailPort;
import com.pawmento.report.application.port.out.HideReportTargetPort;
import com.pawmento.report.domain.ReportDecision;
import com.pawmento.report.domain.ReportDecision.Resolution;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class DecideReportService implements DecideReportUseCase {

	private static final String PENDING = "PENDING";

	private final Clock clock;
	private final CheckReportAdminAccessPort access;
	private final FindReportDetailPort reports;
	private final DecideReportPort decisions;
	private final HideReportTargetPort targets;
	private final GetReportDetailUseCase details;

	// 한 트랜잭션에서 권한 → 입력 → 신고 → 본인 여부 → 상태·버전 → 숨김 → 조건부 갱신 순서로 본다 (#92 처리 저장과 순서).
	// 회원 하드 삭제는 글을 먼저 잠그고 신고 보관본을 갱신한다. 처리도 글(숨김)을 먼저 쓰고 신고를 갱신해 잠금 순서를 맞춘다.
	// 반대 순서면 두 트랜잭션이 서로의 다음 행을 기다려 교착 상태가 된다 (#92-S11, #970 리뷰).
	// 숨김이나 조건부 갱신이 409로 실패하면 예외가 그대로 올라가 숨김까지 롤백된다
	@Override
	@Transactional
	public ReportDetailResult decide(DecideReportCommand command) {
		access.requireAdmin(command.processorId());
		// 결정·메모 형식이 틀리면 신고를 읽기 전에 400이다
		var decision = ReportDecision.of(command.resolution(), command.note());
		var report = reports.find(command.reportId()).orElseThrow(ReportNotFoundException::new);
		if (command.processorId().equals(report.reporterId())
				|| command.processorId().equals(report.targetAuthorId())) {
			throw new ReportOwnDecisionDeniedException();
		}
		if (!PENDING.equals(report.status()) || !report.version().equals(command.expectedVersion())) {
			throw new ReportDecisionConflictException();
		}
		if (decision.resolution() == Resolution.RESOLVED) {
			targets.hide(TargetType.valueOf(report.targetType()), report.targetId(), command.targetVersion());
		}
		var processedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
		if (!decisions.decide(report.reportId(), command.expectedVersion(), decision.resolution().name(),
				command.processorId(), processedAt, decision.note())) {
			throw new ReportDecisionConflictException();
		}
		return details.get(command.processorId(), report.reportId());
	}

}
