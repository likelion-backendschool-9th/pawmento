package com.pawmento.member.application.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 동의 전 막기 설정(pawmento.member.consent-gate.enabled). 기본은 꺼져 있다.
// 동의 화면(5단계)이 개발 서버에 들어간 뒤 켠다. 막기 필터(global/security)도 같은 키를 읽는다 (#506-R3)
@Component
public class ConsentGateSwitch {

	private final boolean enabled;

	ConsentGateSwitch(@Value("${pawmento.member.consent-gate.enabled:false}") boolean enabled) {
		this.enabled = enabled;
	}

	public boolean enabled() {
		return enabled;
	}
}
