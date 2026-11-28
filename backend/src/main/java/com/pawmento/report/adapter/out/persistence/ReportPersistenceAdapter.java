package com.pawmento.report.adapter.out.persistence;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import com.pawmento.report.application.exception.DuplicateReportException;
import com.pawmento.report.application.port.out.LoadLatestReportPort;
import com.pawmento.report.application.port.out.SaveReportPort;
import com.pawmento.report.domain.PreviousReport;
import com.pawmento.report.domain.Report;
import com.pawmento.report.domain.TargetType;

import lombok.RequiredArgsConstructor;

// reports 테이블을 맡는다
@Component
@RequiredArgsConstructor
class ReportPersistenceAdapter implements SaveReportPort, LoadLatestReportPort {

	private final ReportJpaRepository reportJpaRepository;

	@Override
	public Long save(Report report, Instant capturedAt) {
		try {
			// flush해야 부분 고유 인덱스 위반이 커밋 때가 아니라 여기서 난다
			// DB는 마이크로초까지 저장한다
			return reportJpaRepository
				.saveAndFlush(ReportJpaEntity.pending(report, capturedAt.truncatedTo(ChronoUnit.MICROS)))
				.getId();
		}
		catch (DataIntegrityViolationException e) {
			// 중복 확인 뒤 같은 회원의 같은 대상 신고가 먼저 저장됐다. 다른 제약 위반은 그대로 올린다
			if (isViolation(e, ReportJpaEntity.PENDING_UNIQUE_INDEX)) {
				throw new DuplicateReportException(e);
			}
			throw e;
		}
	}

	@Override
	public Optional<PreviousReport> findLatest(TargetType targetType, Long targetId, Long reporterId) {
		return reportJpaRepository
			.findFirstByTargetTypeAndTargetIdAndReporterIdOrderByIdDesc(targetType.name(), targetId, reporterId)
			.map(ReportJpaEntity::toPrevious);
	}

	private static boolean isViolation(DataIntegrityViolationException e, String constraintName) {
		return e.getCause() instanceof ConstraintViolationException violation
				&& constraintName.equalsIgnoreCase(violation.getConstraintName());
	}

}
