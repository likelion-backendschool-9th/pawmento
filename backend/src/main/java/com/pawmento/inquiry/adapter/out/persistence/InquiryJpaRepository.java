package com.pawmento.inquiry.adapter.out.persistence;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.inquiry.domain.InquiryRevocationOutcome;
import com.pawmento.inquiry.domain.InquiryStatus;

import jakarta.persistence.LockModeType;

interface InquiryJpaRepository extends JpaRepository<InquiryJpaEntity, Long> {

	Page<InquiryJpaEntity> findByMemberId(Long memberId, Pageable pageable);

	Page<InquiryJpaEntity> findByStatus(InquiryStatus status, Pageable pageable);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update InquiryJpaEntity i
			set i.answer = :answer, i.answeredBy = :answeredBy, i.answeredAt = :answeredAt,
			  i.status = com.pawmento.inquiry.domain.InquiryStatus.ANSWERED, i.version = i.version + 1
			where i.id = :id and i.version = :expectedVersion
			""")
	int answer(@Param("id") Long id, @Param("expectedVersion") long expectedVersion, @Param("answer") String answer,
			@Param("answeredBy") Long answeredBy, @Param("answeredAt") Instant answeredAt);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select i from InquiryJpaEntity i where i.id = :id")
	Optional<InquiryJpaEntity> findForUpdate(@Param("id") Long id);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update InquiryJpaEntity i set i.revocationRequestId = :requestId
			where i.id = :id and i.revocationRequestId is null
			""")
	int assignRequestId(@Param("id") Long id, @Param("requestId") UUID requestId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update InquiryJpaEntity i
			set i.revocationOutcome = :outcome, i.revocationProcessedAt = :processedAt,
			  i.revocationProcessedBy = :processedBy, i.revocationId = :revocationId,
			  i.revocationStatus = :revocationStatus, i.status = :status, i.version = i.version + 1
			where i.id = :id and i.revocationOutcome is null
			""")
	int recordRevocation(@Param("id") Long id, @Param("outcome") InquiryRevocationOutcome outcome,
			@Param("processedAt") Instant processedAt, @Param("processedBy") Long processedBy,
			@Param("revocationId") Long revocationId, @Param("revocationStatus") String revocationStatus,
			@Param("status") InquiryStatus status);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from InquiryJpaEntity i where i.memberId = :memberId")
	int deleteByMemberIdInBulk(@Param("memberId") Long memberId);
}
