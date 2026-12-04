package com.pawmento.member.adapter.out.records;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.in.PurgeWalksUseCase;
import com.pawmento.member.application.port.out.DeleteLocationRecordsPort;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
class LocationRecordsPurgeAdapter implements DeleteLocationRecordsPort {

	private final PurgeWalksUseCase walks;

	@Override
	public void deleteWrittenBy(Long memberId) {
		walks.deleteWrittenBy(memberId);
	}

}
