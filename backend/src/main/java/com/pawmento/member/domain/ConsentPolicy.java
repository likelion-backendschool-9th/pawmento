package com.pawmento.member.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.pawmento.member.domain.exception.InvalidConsentException;

public final class ConsentPolicy {

	public static final int VERSION = 1;

	private static final Map<ConsentItem, Integer> ITEM_VERSIONS = Map.of(
		ConsentItem.TERMS_OF_SERVICE, 1,
		ConsentItem.PRIVACY, 1,
		ConsentItem.AGE_14, 1,
		ConsentItem.LOCATION, 1);

	private ConsentPolicy() {}

	public static int itemVersion(ConsentItem item) {
		return ITEM_VERSIONS.get(item);
	}

	// 필수 항목. 위치정보 이용약관은 선택이라 빠진다 (#506-R6, 12/3 결정)
	public static Set<ConsentItem> requiredItems() {
		return EnumSet.of(ConsentItem.TERMS_OF_SERVICE, ConsentItem.PRIVACY, ConsentItem.AGE_14);
	}

	// 화면이 보낸 항목 이름을 항목으로 바꾼다. 모르는 이름이 있으면 400이다 (#506-S3)
	public static Set<ConsentItem> parseItems(Set<String> names) {
		if (names == null) {
			return null;
		}
		Set<ConsentItem> items = EnumSet.noneOf(ConsentItem.class);
		for (String name : names) {
			try {
				items.add(ConsentItem.valueOf(name));
			}
			catch (IllegalArgumentException | NullPointerException e) {
				throw new InvalidConsentException();
			}
		}
		return items;
	}

	// 화면이 본 묶음 버전이 지금 버전인가. 옛 버전이면 서비스가 409로 돌려보낸다 (#506-S4)
	public static boolean isCurrent(int version) {
		return version == VERSION;
	}

	// 가입·동의 요청에 값이 있고 필수 항목이 다 들어 있는지 확인한다. 아니면 400이다 (#506-S3)
	public static void requireAgreement(Integer version, Set<ConsentItem> agreed) {
		if (version == null || agreed == null) {
			throw new InvalidConsentException();
		}
		if (!agreed.containsAll(requiredItems())) {
			throw new InvalidConsentException();
		}
	}
}
