package com.pawmento.member.application.port.in;

import java.util.UUID;

// 위치 동의 전체 철회. idempotencyKey는 같은 철회의 재시도를 묶고, expectedRevision은 회원이 확인한 동의 세대다 (#597, #774)
public record RevokeAllLocationConsentCommand(Long memberId, UUID idempotencyKey, long expectedRevision) {
}
