package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import com.pawmento.member.domain.AuthProvider;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

// 하드 삭제 때 지운 소셜 계정의 연결 끊기 대상. 회원은 이미 지워져 회원 id는 두지 않는다 (#155-R6)
// 끊기에 성공하거나, 이미 끊겨 있거나, 같은 계정으로 새 회원이 가입하거나, 3번 실패하면 지운다 (#155-S16, #155-S17)
@Entity
@Table(name = "social_unlink_retry", uniqueConstraints = @UniqueConstraint(
		name = "uk_social_unlink_retry_provider_user", columnNames = { "provider", "provider_user_id" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class SocialUnlinkRetryJpaEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private AuthProvider provider;

	@Column(name = "provider_user_id", nullable = false)
	private String providerUserId;

	// 구글 연결 끊기에 쓰는 암호화한 refresh 토큰. 카카오는 어드민 키로 끊어서 비어 있다
	@Column(name = "encrypted_token", length = 512)
	private String encryptedToken;

	// 실패한 횟수. 3이 되면 포기하고 행을 지운다
	@Column(nullable = false)
	private int attempts;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	static SocialUnlinkRetryJpaEntity of(AuthProvider provider, String providerUserId, String encryptedToken,
			Instant now) {
		SocialUnlinkRetryJpaEntity entity = new SocialUnlinkRetryJpaEntity();
		entity.provider = provider;
		entity.providerUserId = providerUserId;
		entity.encryptedToken = encryptedToken;
		entity.attempts = 0;
		entity.createdAt = now;
		return entity;
	}
}
