package com.pawmento.member.adapter.in.web;

import java.util.UUID;

// 운영자 위치정보 동의 철회 요청 본문 (#828). eraseStoredLocations를 빠뜨리면 동의만 철회로 처리되지 않게 Boolean으로 받아 400으로 거절한다
record OperatorLocationRevocationRequest(String email, Boolean eraseStoredLocations, UUID requestId) {
}
