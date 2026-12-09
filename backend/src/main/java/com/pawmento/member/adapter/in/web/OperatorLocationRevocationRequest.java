package com.pawmento.member.adapter.in.web;

import java.util.UUID;

import com.pawmento.global.web.StrictJson;

import tools.jackson.databind.annotation.JsonDeserialize;

// 메일로 확인한 전체 철회는 접수 당시 회원과 동의 세대를 보낸다 (#1049-R4).
record OperatorLocationRevocationRequest(String email, Boolean eraseStoredLocations, UUID requestId,
		@JsonDeserialize(using = StrictJson.class) Long expectedMemberId,
		@JsonDeserialize(using = StrictJson.class) Long expectedRevision) {
}
