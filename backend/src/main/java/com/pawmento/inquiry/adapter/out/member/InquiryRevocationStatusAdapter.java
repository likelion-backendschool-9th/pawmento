package com.pawmento.inquiry.adapter.out.member;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.port.out.LoadRevocationStatusesPort;
import com.pawmento.member.application.port.in.LoadLocationRevocationStatusesUseCase;

import lombok.RequiredArgsConstructor;

// member의 입력 포트로 철회 작업의 지금 상태를 읽는다 (#1019-R1)
@Component
@RequiredArgsConstructor
class InquiryRevocationStatusAdapter implements LoadRevocationStatusesPort {
	private final LoadLocationRevocationStatusesUseCase statuses;

	@Override
	public Map<Long, String> load(Collection<Long> revocationIds) {
		if (revocationIds.isEmpty()) return Map.of();
		Map<Long, String> found = new HashMap<>();
		statuses.statuses(revocationIds).forEach((id, status) -> found.put(id, status.name()));
		return found;
	}
}
