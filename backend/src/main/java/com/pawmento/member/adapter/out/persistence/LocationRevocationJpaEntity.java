package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.ColumnDefault;

import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.domain.LocationRevocationStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 위치 동의 전체 철회 작업 (#597, #774). 위치·좌표는 넣지 않고 작업을 찾을 최소 식별자와 세대·상태만 둔다 (#597-R9)
// (회원, 키)는 재시도를 묶고, (회원, 세대)는 같은 세대의 철회를 하나로 만든다
@Getter
@Entity
@Table(name = "location_revocation", uniqueConstraints = {
		@UniqueConstraint(name = "uk_location_revocation_key", columnNames = { "member_id", "idempotency_key" }),
		@UniqueConstraint(name = "uk_location_revocation_revision", columnNames = { "member_id", "expected_revision" }) })
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class LocationRevocationJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false, insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_location_revocation_member"))
	private MemberJpaEntity member;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Column(name = "idempotency_key", nullable = false, updatable = false)
	private UUID idempotencyKey;

	@Column(name = "expected_revision", nullable = false, updatable = false)
	private long expectedRevision;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	private LocationRevocationStatus status;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column
	private Instant completedAt;

	// 수락할 때 정한 사진 파기 상한. 이 id까지의 다이어리 사진만 지우고, 재동의 뒤 올린 사진은 건드리지 않는다 (#775)
	@ColumnDefault("0")
	@Column(name = "media_upper_asset_id", nullable = false, updatable = false)
	private long mediaUpperAssetId;

	static LocationRevocationJpaEntity processing(Long memberId, UUID idempotencyKey, long expectedRevision,
			long mediaUpperAssetId, Instant now) {
		LocationRevocationJpaEntity entity = new LocationRevocationJpaEntity();
		entity.memberId = memberId;
		entity.idempotencyKey = idempotencyKey;
		entity.expectedRevision = expectedRevision;
		entity.mediaUpperAssetId = mediaUpperAssetId;
		entity.status = LocationRevocationStatus.PROCESSING;
		entity.createdAt = now;
		return entity;
	}

	LocationRevocationJob toJob() {
		return new LocationRevocationJob(id, memberId, expectedRevision, status, mediaUpperAssetId);
	}
}
