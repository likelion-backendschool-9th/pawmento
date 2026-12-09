package com.pawmento.report.application.service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.ReportDecisionConflictException;
import com.pawmento.report.application.exception.ReportNotFoundException;
import com.pawmento.report.application.exception.ReportOwnDecisionDeniedException;
import com.pawmento.report.application.port.in.DecideReportCommand;
import com.pawmento.report.application.port.in.DecideReportResult;
import com.pawmento.report.application.port.in.DecideReportUseCase;
import com.pawmento.report.application.port.in.GetReportDetailUseCase;
import com.pawmento.report.application.port.out.CheckReportAdminAccessPort;
import com.pawmento.report.application.port.out.DecideReportPort;
import com.pawmento.report.application.port.out.FindReportDetailPort;
import com.pawmento.report.application.port.out.FindSameTargetReportsPort;
import com.pawmento.report.application.port.out.HideReportTargetPort;
import com.pawmento.report.domain.ReportDecision;
import com.pawmento.report.domain.ReportDecision.Resolution;
import com.pawmento.report.domain.TargetType;
import com.pawmento.report.domain.exception.InvalidReportException;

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
	private final FindSameTargetReportsPort sameTarget;

	// 한 트랜잭션에서 권한 → 입력 → 신고 → 본인 여부 → 상태·버전 → 숨김 → 조건부 갱신 순서로 본다 (#92 처리 저장과 순서).
	// 회원 하드 삭제는 글을 먼저 잠그고 신고 보관본을 갱신한다. 처리도 글(숨김)을 먼저 쓰고 신고를 갱신해 잠금 순서를 맞춘다.
	// 반대 순서면 두 트랜잭션이 서로의 다음 행을 기다려 교착 상태가 된다 (#92-S11, #970 리뷰).
	// 숨김이나 조건부 갱신이 409로 실패하면 예외가 그대로 올라가 숨김까지 롤백된다
	@Override
	@Transactional
	public DecideReportResult decide(DecideReportCommand command) {
		access.requireAdmin(command.processorId());
		// 결정·메모와 묶음의 형식이 틀리면 신고를 읽기 전에 400이다
		var decision = ReportDecision.of(command.resolution(), command.note());
		requireValidAlsoDecide(command);
		var report = reports.find(command.reportId()).orElseThrow(ReportNotFoundException::new);
		if (command.processorId().equals(report.reporterId())
				|| command.processorId().equals(report.targetAuthorId())) {
			throw new ReportOwnDecisionDeniedException();
		}
		if (!PENDING.equals(report.status()) || !report.version().equals(command.expectedVersion())) {
			throw new ReportDecisionConflictException();
		}
		requireSameTargetPending(command, report);
		if (decision.resolution() == Resolution.RESOLVED) {
			targets.hide(TargetType.valueOf(report.targetType()), report.targetId(), command.targetVersion());
		}
		var processedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
		// 이 신고와 묶은 신고를 신고 ID 오름차순으로 갱신한다. 하드 삭제의 보관본 정리도 같은 순서로 잠가 교착되지 않는다 (#1088-R3).
		// 하나라도 갱신하지 못하면 그 사이 다른 처리가 커밋된 것이라 409로 전체(숨김 포함)를 되돌린다
		var decided = new ArrayList<DecideReportCommand.ReportRef>(command.alsoDecide());
		decided.add(new DecideReportCommand.ReportRef(report.reportId(), command.expectedVersion()));
		decided.sort(Comparator.comparing(DecideReportCommand.ReportRef::reportId));
		for (var ref : decided) {
			if (!decisions.decide(ref.reportId(), ref.version(), decision.resolution().name(), command.processorId(),
					processedAt, decision.note())) {
				throw new ReportDecisionConflictException();
			}
		}
		return new DecideReportResult(details.get(command.processorId(), report.reportId()), command.alsoDecide().size());
	}

	// 50건까지, 같은 ID 중복과 이 신고 자신은 받지 않는다. ID·버전의 범위는 웹 어댑터가 본다 (#1088-R3)
	private static void requireValidAlsoDecide(DecideReportCommand command) {
		var also = command.alsoDecide();
		if (also.size() > DecideReportCommand.ALSO_DECIDE_LIMIT) {
			throw new InvalidReportException("함께 처리할 신고는 " + DecideReportCommand.ALSO_DECIDE_LIMIT + "건까지예요.");
		}
		var ids = new HashSet<Long>();
		for (var ref : also) {
			if (ref.reportId().equals(command.reportId()) || !ids.add(ref.reportId())) {
				throw new InvalidReportException("함께 처리할 신고에 같은 신고가 두 번 있거나 이 신고가 있어요.");
			}
		}
	}

	// 묶은 신고는 모두 같은 대상의 PENDING이고 관리자가 본 버전이어야 한다. 처리자가 신고자인 신고가 있으면 403이다.
	// 대상 작성자는 같은 대상이라 이 신고에서 이미 봤다 (#1088-R3)
	private void requireSameTargetPending(DecideReportCommand command, FindReportDetailPort.Detail report) {
		if (command.alsoDecide().isEmpty()) {
			return;
		}
		var target = new FindSameTargetReportsPort.Target(report.targetType(), report.targetId());
		var found = sameTarget.findAll(command.alsoDecide().stream().map(DecideReportCommand.ReportRef::reportId).toList())
				.stream().collect(Collectors.toMap(FindSameTargetReportsPort.Pending::reportId, pending -> pending));
		for (var ref : command.alsoDecide()) {
			var pending = found.get(ref.reportId());
			if (pending == null || !pending.target().equals(target)) {
				throw new ReportDecisionConflictException();
			}
			if (command.processorId().equals(pending.reporterId())) {
				throw new ReportOwnDecisionDeniedException();
			}
			if (!PENDING.equals(pending.status()) || !pending.version().equals(ref.version())) {
				throw new ReportDecisionConflictException();
			}
		}
	}

}
