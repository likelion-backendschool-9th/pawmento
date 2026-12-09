package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import com.pawmento.member.application.port.out.LocationRevocationRequest;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 철회의 요청 ID별 결과 기록. 철회를 받아들였거나 탈퇴로 거절한 트랜잭션에서 남기고 바꾸지 않는다.
// 전체 철회면 그 요청이 만들었거나 연결한 작업을 가리킨다. 위치는 담지 않는다
@Getter
@Entity
@Table(name = "location_revocation_request",
		indexes = @Index(name = "ix_location_revocation_request_member", columnList = "member_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class LocationRevocationRequestJpaEntity {

	@Id
	@Column(name = "request_id", nullable = false, updatable = false)
	private UUID requestId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false, insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_location_revocation_request_member"))
	private MemberJpaEntity member;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private LocationRevocationRequest.Outcome outcome;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "revocation_id", insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_location_revocation_request_revocation"))
	private LocationRevocationJpaEntity revocation;

	@Column(name = "revocation_id", updatable = false)
	private Long revocationId;

	@Column(nullable = false, updatable = false)
	private Long processedBy;

	@Column(nullable = false, updatable = false)
	private Instant processedAt;

	// 이 열이 추가되기 전에 저장한 기록은 모두 문의 철회에서 왔다.
	@Enumerated(EnumType.STRING)
	@Column(updatable = false, length = 20)
	private LocationRevocationRequest.Source source;

	static LocationRevocationRequestJpaEntity from(LocationRevocationRequest request) {
		LocationRevocationRequestJpaEntity entity = new LocationRevocationRequestJpaEntity();
		entity.requestId = request.requestId();
		entity.memberId = request.memberId();
		entity.outcome = request.outcome();
		entity.revocationId = request.revocationId();
		entity.processedBy = request.processedBy();
		entity.processedAt = request.processedAt();
		entity.source = request.source();
		return entity;
	}

	LocationRevocationRequest toRequest() {
		return new LocationRevocationRequest(requestId, memberId, outcome, revocationId, processedBy, processedAt,
				source == null ? LocationRevocationRequest.Source.INQUIRY : source);
	}
}
