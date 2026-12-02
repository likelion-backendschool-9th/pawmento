package com.pawmento.member.adapter.in.web;

import java.util.Arrays;
import java.util.List;

import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;

// 지금 받아야 하는 동의 항목과 버전, 본문 주소 (#506-S1)
record ConsentPolicyResponse(int version, List<Item> items) {

	record Item(ConsentItem item, int version, boolean required, String path) {
	}

	static ConsentPolicyResponse current() {
		List<Item> items = Arrays.stream(ConsentItem.values())
			.map(item -> new Item(item, ConsentPolicy.itemVersion(item),
					ConsentPolicy.requiredItems().contains(item), path(item)))
			.toList();
		return new ConsentPolicyResponse(ConsentPolicy.VERSION, items);
	}

	// 약관 본문 화면의 주소. 만 14세 확인은 본문이 없다 (#506 Q2)
	private static String path(ConsentItem item) {
		return switch (item) {
			case TERMS_OF_SERVICE -> "/terms/service";
			case PRIVACY -> "/terms/privacy";
			case AGE_14 -> null;
			case LOCATION -> "/terms/location";
		};
	}

}
