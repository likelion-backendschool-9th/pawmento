package com.pawmento.admin.application.port.out;

import java.time.Instant;

// member가 돌려준 관리자용 회원 기본 정보다 (#665-R1). status는 ACTIVE·WITHDRAWN
public record MemberForAdmin(Long memberId, String nickname, String tag, Instant createdAt, String status) {}
