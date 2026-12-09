package com.pawmento.map.application.port.out;

import java.time.Instant;

public interface LoadMapFamilyLocationReadPolicyPort {

	Policy load();

	record Policy(boolean accountBased, int consentVersion, Instant verifiedHistorySince) {}
}
