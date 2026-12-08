package com.pawmento.inquiry.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import com.pawmento.inquiry.domain.Inquiry;
import com.pawmento.inquiry.domain.InquiryCategory;
import com.pawmento.inquiry.domain.InquiryRevocation;
import com.pawmento.inquiry.domain.InquiryRevocationOutcome;
import com.pawmento.inquiry.domain.InquiryStatus;
import com.pawmento.inquiry.domain.InquiryText;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

// 다른 도메인 테이블에 외래 키를 걸지 않고 회원 ID만 둔다 (#956 데이터).
// version은 @Version이 아니라 답변의 조건부 갱신(InquiryJpaRepository.answer)이 올린다
@Entity
@Table(name = "inquiry", indexes = {
		@Index(name = "ix_inquiry_member_created", columnList = "member_id, created_at"),
		@Index(name = "ix_inquiry_status_created", columnList = "status, created_at")})
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class InquiryJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30)
	private InquiryCategory category;

	@Column(nullable = false, length = InquiryText.TITLE_MAX)
	private String title;

	@Column(nullable = false, length = InquiryText.CONTENT_MAX)
	private String content;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private InquiryStatus status;

	@Column(length = InquiryText.ANSWER_MAX)
	private String answer;

	private Long answeredBy;

	private Instant answeredAt;

	@Column(nullable = false)
	private Instant createdAt;

	@Column(nullable = false)
	private long version;

	// 아래는 위치 철회 문의(#956-R6)만 쓴다. 다른 유형은 모두 null이다
	private Boolean eraseStoredLocations;

	private Long consentRevision;

	@Column(unique = true)
	private UUID revocationRequestId;

	@Enumerated(EnumType.STRING)
	@Column(length = 20)
	private InquiryRevocationOutcome revocationOutcome;

	private Instant revocationProcessedAt;

	private Long revocationProcessedBy;

	private Long revocationId;

	@Column(length = 16)
	private String revocationStatus;

	static InquiryJpaEntity from(Inquiry inquiry) {
		InquiryJpaEntity entity = new InquiryJpaEntity();
		entity.id = inquiry.id();
		entity.memberId = inquiry.memberId();
		entity.category = inquiry.category();
		entity.title = inquiry.title();
		entity.content = inquiry.content();
		entity.status = inquiry.status();
		entity.answer = inquiry.answer();
		entity.answeredBy = inquiry.answeredBy();
		entity.answeredAt = inquiry.answeredAt();
		entity.createdAt = inquiry.createdAt();
		entity.version = inquiry.version();
		entity.eraseStoredLocations = inquiry.eraseStoredLocations();
		entity.consentRevision = inquiry.consentRevision();
		entity.revocationRequestId = inquiry.revocationRequestId();
		InquiryRevocation revocation = inquiry.revocation();
		if (revocation != null) {
			entity.revocationOutcome = revocation.outcome();
			entity.revocationProcessedAt = revocation.processedAt();
			entity.revocationProcessedBy = revocation.processedBy();
			entity.revocationId = revocation.revocationId();
			entity.revocationStatus = revocation.revocationStatus();
		}
		return entity;
	}

	Inquiry toDomain() {
		InquiryRevocation revocation = revocationOutcome == null ? null
				: new InquiryRevocation(revocationOutcome, revocationProcessedAt, revocationProcessedBy, revocationId,
						revocationStatus);
		return new Inquiry(id, memberId, category, title, content, status, answer, answeredBy, answeredAt, createdAt,
				version, eraseStoredLocations, consentRevision, revocationRequestId, revocation);
	}
}
