package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 탈퇴 대기 회원이 복구할 때 한 번 쓰는 토큰 (#155-R3, #155-R4)
@Getter
@Entity
@Table(name = "member_restore_token",
		uniqueConstraints = @UniqueConstraint(name = "uk_member_restore_token_hash", columnNames = "token_hash"),
		indexes = @Index(name = "idx_member_restore_token_member", columnList = "member_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class MemberRestoreTokenJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false, insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_member_restore_token_member"))
	private MemberJpaEntity member;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Column(name = "token_hash", nullable = false, updatable = false, length = 64)
	private String tokenHash;

	// 발급할 때의 탈퇴 세대. 다시 탈퇴하면 회원의 세대가 올라가 이 토큰은 맞지 않는다
	@Column(nullable = false, updatable = false)
	private int authVersion;

	@Column(nullable = false, updatable = false)
	private Instant expiresAt;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	static MemberRestoreTokenJpaEntity issue(Long memberId, String tokenHash, int authVersion, Instant expiresAt,
			Instant createdAt) {
		MemberRestoreTokenJpaEntity entity = new MemberRestoreTokenJpaEntity();
		entity.memberId = memberId;
		entity.tokenHash = tokenHash;
		entity.authVersion = authVersion;
		entity.expiresAt = expiresAt;
		entity.createdAt = createdAt;
		return entity;
	}
}
