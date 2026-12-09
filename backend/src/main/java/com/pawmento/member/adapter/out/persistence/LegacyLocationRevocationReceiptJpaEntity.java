package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.util.UUID;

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
import lombok.NoArgsConstructor;

@Entity
@Table(name = "legacy_location_revocation_receipt",
		indexes = @Index(name = "ix_legacy_location_revocation_receipt_member", columnList = "member_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class LegacyLocationRevocationReceiptJpaEntity {

	@Id
	@Column(nullable = false, updatable = false)
	private UUID receiptId;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false, insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_legacy_location_revocation_receipt_member"))
	private MemberJpaEntity member;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Column(nullable = false, updatable = false)
	private Instant receivedAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MatchStatus matchStatus;

	LegacyLocationRevocationReceiptJpaEntity(UUID receiptId, Long memberId, Instant receivedAt) {
		this.receiptId = receiptId;
		this.memberId = memberId;
		this.receivedAt = receivedAt;
		this.matchStatus = MatchStatus.UNMATCHED;
	}

	private enum MatchStatus {
		UNMATCHED
	}
}
