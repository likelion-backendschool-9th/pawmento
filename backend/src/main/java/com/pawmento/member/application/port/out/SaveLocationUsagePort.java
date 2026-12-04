package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.time.LocalDate;

import com.pawmento.member.domain.LocationUsage;

// 확인자료 한 줄을 남긴다. 같은 날 같은 내용이 이미 있으면 새로 넣지 않는다 (#510-R1)
public interface SaveLocationUsagePort {
	void save(LocationUsage usage, Instant usedAt, LocalDate usedOn);
}
