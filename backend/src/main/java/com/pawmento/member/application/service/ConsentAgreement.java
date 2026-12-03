package com.pawmento.member.application.service;

import java.util.Set;

import com.pawmento.member.application.exception.ConsentOutdatedException;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;
import com.pawmento.member.domain.Member;

// 가입(#506-S2~S4)과 동의하기(#506-S9)가 같은 규칙으로 동의를 확인하고 회원에 적는다
final class ConsentAgreement {

	private ConsentAgreement() {
	}

	// 옛 버전이면 항목 이름·구성이 달라졌을 수 있어, 이름 해석(400)과 누락(400)보다 먼저 409로 다시 보게 한다 (#506-S4)
	static Set<ConsentItem> check(Integer version, Set<String> names) {
		if (version != null && !ConsentPolicy.isCurrent(version)) {
			throw new ConsentOutdatedException();
		}
		Set<ConsentItem> agreed = ConsentPolicy.parseItems(names);
		ConsentPolicy.requireAgreement(version, agreed);
		return agreed;
	}

	// 지금 묶음 버전에 동의했다고 적는다. 위치정보는 선택이라 체크했을 때만 적는다 (#506-S2·S9)
	static void apply(Member member, Set<ConsentItem> agreed) {
		member.agreeConsent(ConsentPolicy.VERSION);
		if (agreed.contains(ConsentItem.LOCATION)) {
			member.agreeLocationConsent(ConsentPolicy.itemVersion(ConsentItem.LOCATION));
		}
	}
}
