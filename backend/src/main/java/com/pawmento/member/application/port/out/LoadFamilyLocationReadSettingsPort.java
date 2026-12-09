package com.pawmento.member.application.port.out;

import java.time.Instant;

public interface LoadFamilyLocationReadSettingsPort {

	int approvedConsentVersion();

	Instant verifiedHistorySince();
}
