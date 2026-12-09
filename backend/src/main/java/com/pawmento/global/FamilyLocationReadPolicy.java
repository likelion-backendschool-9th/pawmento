package com.pawmento.global;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.in.GetConsentPolicyUseCase;

@Component
public final class FamilyLocationReadPolicy {

	// 운영의 제공 범위 승인을 받은 위치정보 동의 버전이다. 0은 기존 기록별 공유 계약을 유지한다.
	private final int approvedVersion;
	private final int currentVersion;
	// 이 시각보다 앞선 위치는 개별 철회 근거 없이 제공하지 않는다.
	private final Instant historySince;

	public FamilyLocationReadPolicy(GetConsentPolicyUseCase consentPolicy,
			@Value("${pawmento.location.family-account-consent-version:0}") int approvedVersion,
			@Value("${pawmento.location.family-revocation-history-since:}") String historySince) {
		this.approvedVersion = approvedVersion;
		this.currentVersion = consentPolicy.get().items().stream()
			.filter(item -> item.item().equals("LOCATION"))
			.findFirst().orElseThrow().version();
		this.historySince = historySince.isBlank() ? null : Instant.parse(historySince);
	}

	public boolean accountBased() {
		return approvedVersion > 0;
	}

	public int consentVersion() {
		return approvedVersion == currentVersion ? approvedVersion : 0;
	}

	public String verifiedHistorySince() {
		return historySince == null ? null : historySince.toString();
	}
}
