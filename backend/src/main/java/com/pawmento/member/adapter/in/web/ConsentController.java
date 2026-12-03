package com.pawmento.member.adapter.in.web;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.member.application.port.in.GetConsentPolicyUseCase;

import lombok.RequiredArgsConstructor;

// 가입·동의 화면이 보여 줄 동의 목록. 로그인 없이 부른다 (#506-R1)
@RestController
@RequestMapping("/consents")
@RequiredArgsConstructor
class ConsentController {

	private final GetConsentPolicyUseCase getConsentPolicy;

	@GetMapping("/policy")
	ConsentPolicyResponse policy() {
		return ConsentPolicyResponse.from(getConsentPolicy.get());
	}

}
