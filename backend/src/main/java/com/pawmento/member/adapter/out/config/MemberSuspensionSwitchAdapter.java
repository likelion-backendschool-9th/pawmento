package com.pawmento.member.adapter.out.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.CheckMemberSuspensionSwitchPort;

// 서비스가 설정을 직접 읽지 않도록 정지 스위치를 출력 포트로 넘긴다. 쓰기 제한(#1017 작업 순서 2)이 배포된 뒤 켠다
@Component
class MemberSuspensionSwitchAdapter implements CheckMemberSuspensionSwitchPort {

	private final boolean enabled;

	MemberSuspensionSwitchAdapter(@Value("${pawmento.member.suspension.enabled:false}") boolean enabled) {
		this.enabled = enabled;
	}

	@Override
	public boolean enabled() {
		return enabled;
	}
}
