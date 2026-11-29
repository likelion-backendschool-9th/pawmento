package com.pawmento.report.adapter.out.persistence;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

interface ReportJpaRepository extends JpaRepository<ReportJpaEntity, Long> {

	Optional<ReportJpaEntity> findFirstByTargetTypeAndTargetIdAndReporterIdOrderByIdDesc(String targetType,
			Long targetId, Long reporterId);

	// 운영 목록: ix_reports_status_id(status, id DESC)를 탄다
	List<ReportJpaEntity> findByStatusOrderByIdDesc(String status, Limit limit);

	List<ReportJpaEntity> findByStatusAndIdLessThanOrderByIdDesc(String status, Long beforeId, Limit limit);

}
