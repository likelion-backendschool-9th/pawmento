package com.pawmento.member.domain;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import com.pawmento.member.domain.exception.ConsentOutdatedException;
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

	// 가입·동의 요청을 확인한다. 화면이 본 버전이 옛 것이면 409, 필수 항목이 빠지면 400이다 (#506-S3·S4)
	public static void requireAgreement(Integer version, Set<ConsentItem> agreed) {
		if (version == null || agreed == null) {
			throw new InvalidConsentException();
		}
		if (version != VERSION) {
			throw new ConsentOutdatedException();
		}
		if (!agreed.containsAll(requiredItems())) {
			throw new InvalidConsentException();
		}
	}
}
