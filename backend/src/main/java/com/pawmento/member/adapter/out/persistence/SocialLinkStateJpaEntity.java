package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import com.pawmento.member.application.port.out.SocialLinkState;
import com.pawmento.member.domain.AuthProvider;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

// 소셜 연결 요청 확인값 (#109-R4). 원래 값이 아니라 해시만 둔다. 연결을 마치면 한 번에 지워 소비한다
@Getter
@Entity
@Table(name = "social_link_state",
		uniqueConstraints = @UniqueConstraint(name = "uk_social_link_state_hash", columnNames = "state_hash"),
		indexes = { @Index(name = "idx_social_link_state_browser", columnList = "browser_hash"),
				@Index(name = "idx_social_link_state_member", columnList = "member_id") })
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class SocialLinkStateJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false, insertable = false, updatable = false,
			foreignKey = @ForeignKey(name = "fk_social_link_state_member"))
	private MemberJpaEntity member;

	@Column(name = "member_id", nullable = false, updatable = false)
	private Long memberId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 20)
	private AuthProvider provider;

	@Column(name = "state_hash", nullable = false, updatable = false, length = 64)
	private String stateHash;

	@Column(name = "browser_hash", nullable = false, updatable = false, length = 64)
	private String browserHash;

	@Column(nullable = false, updatable = false)
	private Instant expiresAt;

	static SocialLinkStateJpaEntity from(SocialLinkState state) {
		SocialLinkStateJpaEntity entity = new SocialLinkStateJpaEntity();
		entity.memberId = state.memberId();
		entity.provider = state.provider();
		entity.stateHash = state.stateHash();
		entity.browserHash = state.browserHash();
		entity.expiresAt = state.expiresAt();
		return entity;
	}
}
