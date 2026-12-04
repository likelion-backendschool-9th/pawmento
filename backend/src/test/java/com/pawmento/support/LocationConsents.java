package com.pawmento.support;

import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.AgreeLocationConsentCommand;
import com.pawmento.member.application.port.in.AgreeLocationConsentUseCase;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;

// 산책처럼 위치를 저장하는 기능은 위치정보 이용약관 동의가 필요하다(#506-S15). 그 기능을 준비 단계로 쓰는
// 시나리오 테스트가 가입한 회원을 지금 버전에 동의한 상태로 만든다. 동의 API 자체는 member의 LocationConsentScenarioTest가,
// 동의 없이 막히는 것은 map의 WalkLocationConsentScenarioTest가 확인한다.
// 테스트 소스의 com.pawmento 아래라 @SpringBootTest마다 컴포넌트 스캔으로 들어온다 (SignUpTokens와 같음)
@Component
public class LocationConsents {

	private final AgreeLocationConsentUseCase agreeLocationConsent;

	public LocationConsents(AgreeLocationConsentUseCase agreeLocationConsent) {
		this.agreeLocationConsent = agreeLocationConsent;
	}

	public void agree(long memberId) {
		agreeLocationConsent
			.agree(new AgreeLocationConsentCommand(memberId, ConsentPolicy.itemVersion(ConsentItem.LOCATION)));
	}

}
