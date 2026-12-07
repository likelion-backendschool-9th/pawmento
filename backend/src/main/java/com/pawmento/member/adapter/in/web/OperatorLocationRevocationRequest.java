package com.pawmento.member.adapter.in.web;

import java.util.UUID;

// 운영자 위치정보 동의 철회 요청 본문 (#828)
record OperatorLocationRevocationRequest(String email, boolean eraseStoredLocations, UUID requestId) {
}
