package com.pawmento.inquiry.adapter.out.persistence;

import java.time.Instant;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.pawmento.inquiry.domain.InquiryStatus;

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

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("delete from InquiryJpaEntity i where i.memberId = :memberId")
	int deleteByMemberIdInBulk(@Param("memberId") Long memberId);
}
