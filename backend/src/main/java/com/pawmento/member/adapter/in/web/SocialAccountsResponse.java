package com.pawmento.member.adapter.in.web;

import java.time.Instant;
import java.util.List;

import com.pawmento.member.application.port.in.SocialAccountsResult;

// #109-S5 연결 목록 응답. 제공자 사용자 id는 없다
record SocialAccountsResponse(boolean hasPassword, List<Item> socialAccounts) {

	record Item(String provider, Instant linkedAt) {
	}

	static SocialAccountsResponse from(SocialAccountsResult result) {
		return new SocialAccountsResponse(result.hasPassword(), result.socialAccounts().stream()
				.map(account -> new Item(account.provider(), account.linkedAt()))
				.toList());
	}
}
