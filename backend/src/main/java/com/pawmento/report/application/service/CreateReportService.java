package com.pawmento.report.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.exception.ReportSnapshotChangedException;
import com.pawmento.report.application.exception.ReportTargetNotFoundException;
import com.pawmento.report.application.port.in.CreateReportCommand;
import com.pawmento.report.application.port.in.CreateReportUseCase;
import com.pawmento.report.application.port.out.CheckReporterSuspensionPort;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.LoadReportTargetPort;
import com.pawmento.report.application.port.out.LockReportSnapshotMediaPort;
import com.pawmento.report.application.port.out.SaveReportPort;
import com.pawmento.report.application.port.out.HoldReportTargetAuthorPort;
import com.pawmento.report.domain.Report;
import com.pawmento.report.domain.ReportTarget;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

// 이미지의 공유 권고 잠금은 접수 커밋까지 파일을 보호한다. 대상(글) 행은 잠그지 않으므로 작성자의 글 수정·삭제는 기다리지 않는다.
// 다만 대상 작성자의 회원 행은 접수 커밋까지 공유 잠금으로 잡으므로, 탈퇴·하드 삭제처럼 회원 행을 바꾸는 요청은 접수 커밋을 잠깐 기다린다(#583).
// 잠금 뒤 다시 읽은 판으로 접수하므로, 그 뒤 작성자가 대상을 고치거나 지워도 스냅샷은 유지된다(#112-S13).
// 신고의 created_at은 스냅샷 캡처 시각이므로, 잠금을 얻고 다시 읽기 직전에 정한다(#498-S9).
@Service
@RequiredArgsConstructor
public class CreateReportService implements CreateReportUseCase {

	private static final int MAX_SNAPSHOT_READS = 3;

	private final LoadReportTargetPort loadReportTargetPort;
	private final HoldReportTargetAuthorPort holdReportTargetAuthorPort;
	private final LockReportSnapshotMediaPort lockReportSnapshotMediaPort;
	private final LoadLatestReportPort loadLatestReportPort;
	private final SaveReportPort saveReportPort;
	private final CheckReporterSuspensionPort reporterSuspension;
	private final Clock clock;

	@Override
	@Transactional
	public Long create(CreateReportCommand command) {
		// 정지 중인 회원은 대상 확인보다 먼저 거절한다. 대상이 있는지 알려 주지 않는다 (#1017-R3)
		reporterSuspension.requireNotSuspended(command.memberId());
		TargetType type = TargetType.from(command.targetType());
		Long targetId = command.targetId();
		// 작성자를 알려고 먼저 잠그지 않고 읽는다
		ReportTarget first = loadReportTargetPort.load(type, targetId).orElseThrow(ReportTargetNotFoundException::new);
		// 대상 작성자의 회원 행을 공유 잠금으로 먼저 잡는다. 하드 삭제가 먼저면 그 커밋을 기다린 뒤 아래에서 다시 읽어
		// 대상 없음이 되고, 접수가 먼저면 하드 삭제가 이 신고의 커밋을 기다린 뒤 보관본까지 비운다.
		// 글 행은 잠그지 않아 작성자의 글 수정·삭제는 기다리지 않는다(#112-S13). 회원 행을 바꾸는 탈퇴 같은 요청은 접수 커밋을 기다린다.
		// 잠금 순서는 회원 → 이미지다 (#583)
		holdReportTargetAuthorPort.hold(first.authorId());
		List<Long> unlockedIds = first.attachmentIds();
		Set<Long> lockedIds = new HashSet<>();
		for (int reads = 0; reads < MAX_SNAPSHOT_READS; reads++) {
			for (Long assetId : unlockedIds.stream().distinct().sorted().toList()) {
				lockReportSnapshotMediaPort.lockShared(assetId);
				lockedIds.add(assetId);
			}
			// 잠금을 기다린 뒤 새 SQL 문장에서 제목·본문·버전·첨부를 한 시점에 읽는다.
			Instant capturedAt = clock.instant();
			ReportTarget target = loadReportTargetPort.load(type, targetId)
				.orElseThrow(ReportTargetNotFoundException::new);
			unlockedIds = target.attachmentIds().stream().filter(id -> !lockedIds.contains(id)).toList();
			if (unlockedIds.isEmpty()) {
				return save(command, target, capturedAt);
			}
		}
		throw new ReportSnapshotChangedException();
	}

	private Long save(CreateReportCommand command, ReportTarget target, Instant capturedAt) {
		Report report = Report.receive(target, command.memberId(), command.reasonType(), command.reasonDetail());
		// 재신고 판정은 그 회원의 가장 최근 신고만 본다. 기각된 뒤 대상이 고쳐졌을 때만 다시 받는다(#112-S4)
		loadLatestReportPort.findLatest(target.type(), target.id(), command.memberId())
			.filter(previous -> !previous.allowsNewReportOn(target.version()))
			.ifPresent(previous -> {
				throw new DuplicateReportException();
			});
		// 확인과 저장 사이에 같은 요청이 끼어들면 저장소가 PENDING 부분 고유 인덱스로 막는다(#112-S5)
		return saveReportPort.save(report, capturedAt);
	}

}
