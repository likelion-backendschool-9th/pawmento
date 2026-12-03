package com.pawmento.member.adapter.in.web;

import java.util.List;

import com.pawmento.member.application.port.in.ConsentPolicyResult;

// 지금 받아야 하는 동의 항목과 버전, 본문 주소 (#506-S1)
record ConsentPolicyResponse(int version, List<Item> items) {

	record Item(String item, int version, boolean required, String path) {
	}

	static ConsentPolicyResponse from(ConsentPolicyResult result) {
		return new ConsentPolicyResponse(result.version(), result.items().stream()
			.map(i -> new Item(i.item(), i.version(), i.required(), path(i.item())))
			.toList());
	}

	// 약관 본문 화면의 주소. 만 14세 확인은 본문이 없다 (#506 Q2)
	private static String path(String item) {
		return switch (item) {
			case "TERMS_OF_SERVICE" -> "/terms/service";
			case "PRIVACY" -> "/terms/privacy";
			case "LOCATION" -> "/terms/location";
			default -> null;
		};
	}

}
