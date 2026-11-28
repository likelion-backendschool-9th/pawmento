package com.pawmento.report.adapter.out.persistence;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

interface ReportJpaRepository extends JpaRepository<ReportJpaEntity, Long> {

	Optional<ReportJpaEntity> findFirstByTargetTypeAndTargetIdAndReporterIdOrderByIdDesc(String targetType,
			Long targetId, Long reporterId);

}
