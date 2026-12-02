package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import com.pawmento.member.domain.ConsentItem;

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

// 동의 이력. 쌓기만 하고 고치지 않는다. 회원이 하드 삭제될 때 함께 지운다 (#506 정한 것)
@Entity
@Table(name = "member_consent", indexes = @Index(name = "idx_member_consent_member", columnList = "member_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class MemberConsentJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 30, updatable = false)
	private ConsentItem item;

	@Column(nullable = false, updatable = false)
	private int itemVersion;

	@Column(nullable = false, updatable = false)
	private Instant agreedAt;

	MemberConsentJpaEntity(Long memberId, ConsentItem item, int itemVersion, Instant agreedAt) {
		this.memberId = memberId;
		this.item = item;
		this.itemVersion = itemVersion;
		this.agreedAt = agreedAt;
	}

}
