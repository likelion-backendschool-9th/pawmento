package com.pawmento.member.adapter.out.persistence;

import java.time.Instant;
import java.time.LocalDate;

import com.pawmento.member.domain.EmailVerification;
import com.pawmento.member.domain.VerificationPurpose;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.AccessLevel;

@Entity
@Table(name = "email_verification", uniqueConstraints = @UniqueConstraint(
    name = EmailVerificationJpaEntity.EMAIL_PURPOSE_UNIQUE_CONSTRAINT, columnNames = { "email", "purpose" }))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class EmailVerificationJpaEntity {
    static final String EMAIL_PURPOSE_UNIQUE_CONSTRAINT = "uk_email_verification_email_purpose";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 254)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private VerificationPurpose purpose;

    @Column(nullable = false, length = 64)
    private String codeHash;

    @Column(nullable = false, length = 36)
	private String sendId;

    @Column(nullable = false)
    private int failedAttempts;

    @Column(nullable = false)
    private Instant codeExpiresAt;

    @Column(nullable = false)
    private Instant sentAt;

	@Column
	private Instant verifiedAt;

	@Column(length = 64)
	private String tokenHash;

	@Column
	private Instant tokenExpiresAt;

    @Column
    private LocalDate sendDate;

    @Column
    private Integer sendCount;

    static EmailVerificationJpaEntity from(EmailVerification verification) {
        EmailVerificationJpaEntity entity = new EmailVerificationJpaEntity();
        entity.id = verification.getId();
        entity.email = verification.getEmail();
        entity.purpose = verification.getPurpose();
        entity.codeHash = verification.getCodeHash();
        entity.sendId = verification.getSendId();
        entity.failedAttempts = verification.getFailedAttempts();
        entity.codeExpiresAt = verification.getCodeExpiresAt();
        entity.sentAt = verification.getSentAt();
        entity.verifiedAt = verification.getVerifiedAt();
        entity.tokenHash = verification.getTokenHash();
        entity.tokenExpiresAt = verification.getTokenExpiresAt();
        entity.sendDate = verification.getSendDate();
        entity.sendCount = verification.getSendCount();
        return entity;
    }

    EmailVerification toDomain() {
        return EmailVerification.restore(id, email, purpose, codeHash, sendId, failedAttempts, codeExpiresAt, sentAt, verifiedAt, tokenHash, tokenExpiresAt, sendDate, sendCount == null ? 0 : sendCount);
    }
}
