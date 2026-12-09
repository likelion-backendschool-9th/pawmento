package com.pawmento.family.domain;

import java.time.Duration;
import java.time.Instant;

import lombok.Getter;

@Getter
public class PetInviteCode {

    // 10분 동안 여러 명이 같은 코드로 가족이 될 수 있다. 써도 지우지 않고 만료로만 막는다 (12/9 QA, #1046)
    public static final Duration VALID_FOR = Duration.ofMinutes(10);

    private Long id;

    private Long petId;

    private String codeHash;

    private Long issuerMemberId;

    private Instant expiresAt;

    private Instant createdAt;

    private PetInviteCode(Long petId, String codeHash, Long issuerMemberId, Instant expiresAt, Instant createdAt) {
        this.petId = petId;
        this.codeHash = codeHash;
        this.issuerMemberId = issuerMemberId;
        this.expiresAt = expiresAt;
        this.createdAt = createdAt;
    }

    public static PetInviteCode issue(Long petId, String codeHash, Long issuerMemberId, Instant now) {
        if (petId == null) {
            throw new IllegalArgumentException("반려동물이 필요합니다.");
        }
        if (codeHash == null || codeHash.isBlank()) {
            throw new IllegalArgumentException("코드 해시가 필요합니다.");
        }
        if (issuerMemberId == null) {
            throw new IllegalArgumentException("발급한 회원이 필요합니다.");
        }
        return new PetInviteCode(petId, codeHash, issuerMemberId, now.plus(VALID_FOR), now);
    }

    public static PetInviteCode restore(Long id, Long petId, String codeHash, Long issuerMemberId, Instant expiresAt, Instant createdAt) {
        PetInviteCode code = new PetInviteCode(petId, codeHash, issuerMemberId, expiresAt, createdAt);
        code.id = id;
        return code;
    }

    // 저장된 만료 시각과 발급 시각 + 10분 중 이른 쪽까지만 쓸 수 있다.
    // 배포 전에 24시간으로 만든 코드도 발급 10분 뒤부터는 쓰지 못한다 (#1059 리뷰)
    public boolean isUsableAt(Instant now) {
        return now.isBefore(effectiveExpiresAt());
    }

    public long remainingValidityMs(Instant now) {
        return Math.max(0, Duration.between(now, effectiveExpiresAt()).toMillis());
    }

    private Instant effectiveExpiresAt() {
        Instant latestExpiry = createdAt.plus(VALID_FOR);
        return expiresAt.isBefore(latestExpiry) ? expiresAt : latestExpiry;
    }

}
