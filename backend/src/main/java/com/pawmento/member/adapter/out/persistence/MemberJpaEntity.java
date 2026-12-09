package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;

import org.hibernate.annotations.ColumnDefault;

import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.MemberStatus;
import com.pawmento.member.domain.SignupCompletion;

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

// 기존 테이블·컬럼·제약 이름을 유지한다. DB 매핑은 도메인과 분리한다.
@Entity
@Table(name = "member", uniqueConstraints = {
		@UniqueConstraint(name = MemberJpaEntity.EMAIL_UNIQUE_CONSTRAINT, columnNames = "email"),
		@UniqueConstraint(name = MemberJpaEntity.NICKNAME_TAG_UNIQUE_CONSTRAINT,
			columnNames = { "nickname", "tag"}) })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class MemberJpaEntity {
	static final String EMAIL_UNIQUE_CONSTRAINT = "uk_member_email";
	static final String NICKNAME_TAG_UNIQUE_CONSTRAINT = "uk_member_nickname_tag";

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 254)
	private String email;

	@Column
	private String passwordHash;

	@Column(nullable = false, length = 20)
	private String nickname;

	@Column(nullable = false, length = 4)
	private String tag;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private MemberRole role;

	@Column(nullable = false, updatable = false)
	private Instant createdAt;

	@Column
	private Instant nicknameChangedAt;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	@ColumnDefault("'ACTIVE'")
	private MemberStatus status;

	@Column
	private Instant withdrawnAt;

	@Column(nullable = false)
	@ColumnDefault("1")
	private int authVersion;

	// 동의한 약관 묶음 버전 (#506). 이 기능 전에 가입한 회원은 null
	@Column
	private Integer consentVersion;

	// 동의한 위치정보 이용약관 버전 (#506-R6). 동의하지 않았으면 null
	@Column
	private Integer locationConsentVersion;

	// 위치 동의 세대 (#774). 이 열이 생기기 전 회원은 0으로 채워진다
	@Column(nullable = false)
	@ColumnDefault("0")
	private long locationConsentRevision;

	private Instant lastLocationRevokedAt;

	private Long lastLocationRevokedRevision;

	// 가입 완료 집계 (#815). 이 열이 생기기 전 회원은 UNKNOWN으로 채워지고, db/member-signup-completion.sql이 판별 가능한 회원만 바꾼다
	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 16)
	@ColumnDefault("'UNKNOWN'")
	private SignupCompletion signupCompletion;

	@Column
	private Instant signupCompletedAt;

	static MemberJpaEntity from(Member member) {
		MemberJpaEntity entity = new MemberJpaEntity();
		entity.id = member.getId();
		entity.email = member.getEmail();
		entity.passwordHash = member.getPasswordHash();
		entity.nickname = member.getNickname();
		entity.tag = member.getTag();
		entity.role = member.getRole();
		entity.createdAt = member.getCreatedAt();
		entity.nicknameChangedAt = member.getNicknameChangedAt();
		entity.status = member.getStatus();
		entity.withdrawnAt = member.getWithdrawnAt();
		entity.authVersion = member.getAuthVersion();
		entity.consentVersion = member.getConsentVersion();
		entity.locationConsentVersion = member.getLocationConsentVersion();
		entity.locationConsentRevision = member.getLocationConsentRevision();
		entity.lastLocationRevokedAt = member.getLastLocationRevokedAt();
		entity.lastLocationRevokedRevision = member.getLastLocationRevokedRevision();
		entity.signupCompletion = member.getSignupCompletion();
		entity.signupCompletedAt = member.getSignupCompletedAt();
		return entity;
	}

	Member toDomain() {
		return Member.restore(id, email, passwordHash, nickname, tag, role, createdAt,
				nicknameChangedAt, status, withdrawnAt, authVersion,
				consentVersion, locationConsentVersion, locationConsentRevision,
				signupCompletion, signupCompletedAt, lastLocationRevokedAt, lastLocationRevokedRevision);
	}
}
