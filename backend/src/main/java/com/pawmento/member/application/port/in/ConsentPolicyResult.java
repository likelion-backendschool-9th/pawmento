package com.pawmento.member.application.port.in;

import java.util.List;

// 항목 이름은 문자열로 내보낸다. 웹 어댑터가 도메인을 보지 않게 하기 위해서다 (#52-S9)
public record ConsentPolicyResult(int version, List<Item> items) {

	public record Item(String item, int version, boolean required) {
	}

}
