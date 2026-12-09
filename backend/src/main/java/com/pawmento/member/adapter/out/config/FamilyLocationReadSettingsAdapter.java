package com.pawmento.member.adapter.out.config;

import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.LoadFamilyLocationReadSettingsPort;

@Component
class FamilyLocationReadSettingsAdapter implements LoadFamilyLocationReadSettingsPort {

	private final int approvedVersion;
	private final Instant historySince;

	FamilyLocationReadSettingsAdapter(
			@Value("${pawmento.location.family-account-consent-version:0}") int approvedVersion,
			@Value("${pawmento.location.family-revocation-history-since:}") String historySince) {
		this.approvedVersion = approvedVersion;
		this.historySince = historySince.isBlank() ? null : Instant.parse(historySince);
	}

	@Override
	public int approvedConsentVersion() {
		return approvedVersion;
	}

	@Override
	public Instant verifiedHistorySince() {
		return historySince;
	}
}
