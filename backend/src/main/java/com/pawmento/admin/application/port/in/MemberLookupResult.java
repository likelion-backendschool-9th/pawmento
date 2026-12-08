package com.pawmento.admin.application.port.in;

import java.time.Instant;

// 관리자가 보는 회원 기본 정보와 직접 소유한 반려동물 수다. 이메일·역할·인증·동의 정보는 담지 않는다 (#665-R1, #748-R1).
// status는 ACTIVE·WITHDRAWN
public record MemberLookupResult(
    Long memberId, String nickname, String tag, Instant createdAt, String status, int ownedPetCount) {}
