package com.pawmento.diary.application.port.out;

import java.time.Instant;

public interface LoadDiaryFamilyLocationReadPolicyPort {

	Policy load();

	record Policy(boolean accountBased, int consentVersion, Instant verifiedHistorySince) {}
}
