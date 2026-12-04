package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.time.LocalDate;

import com.pawmento.member.domain.LocationUsage;

// 확인자료 한 줄을 남긴다. 가족 표시는 같은 날·같은 주인·같은 가족·같은 취득경로면 새로 넣지 않는다 (#510 Q2)
public interface SaveLocationUsagePort {
	void save(LocationUsage usage, Instant usedAt, LocalDate usedOn);
}
