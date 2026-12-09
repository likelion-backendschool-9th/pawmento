package com.pawmento.member.application.port.in;

import java.time.Instant;

public interface GetFamilyLocationReadPolicyUseCase {

	Policy get();

	record Policy(boolean accountBased, int consentVersion, Instant verifiedHistorySince) {}
}
