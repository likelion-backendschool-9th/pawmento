package com.pawmento.member.adapter.in.web;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.member.application.port.in.RevokeLocationConsentByOperatorCommand;
import com.pawmento.member.application.port.in.RevokeLocationConsentByOperatorUseCase;

import lombok.RequiredArgsConstructor;

// 관리자 전용이다. 실제 경로는 /api/v1/admin/location-consent-revocations이고 /api/v1/admin/** 은 ADMIN 역할만 들어온다.
// 서비스가 요청마다 지금 역할로 한 번 더 확인한다 (#828)
@RestController
@RequestMapping("/admin/location-consent-revocations")
@RequiredArgsConstructor
class AdminLocationConsentController {

	private final RevokeLocationConsentByOperatorUseCase revokeLocationConsentByOperator;

	@PostMapping("/target")
	RevokeLocationConsentByOperatorUseCase.Target findTarget(@LoginMember Long operatorId,
			@RequestBody TargetRequest request) {
		return revokeLocationConsentByOperator.findTarget(operatorId, request.email());
	}

	private record TargetRequest(String email) {}

	// 메일로 접수한 위치정보 동의 철회를 처리한다.
	@PostMapping
	OperatorLocationRevocationResponse revoke(@LoginMember Long operatorId,
			@RequestBody OperatorLocationRevocationRequest request) {
		return OperatorLocationRevocationResponse.from(revokeLocationConsentByOperator.revoke(
				new RevokeLocationConsentByOperatorCommand(operatorId, request.email(), request.eraseStoredLocations(),
						request.requestId(), request.expectedMemberId(), request.expectedRevision())));
	}
}
