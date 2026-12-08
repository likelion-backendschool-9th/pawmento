package com.pawmento.inquiry.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.port.out.LoadLocationConsentRevisionPort;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;

import lombok.RequiredArgsConstructor;

// 위치 철회 문의를 접수할 때의 위치 동의 세대 (#956-R6)
@Component
@RequiredArgsConstructor
class InquiryConsentRevisionAdapter implements LoadLocationConsentRevisionPort {
	private final GetLocationConsentUseCase consents;

	@Override
	public long currentRevision(Long memberId) {
		return consents.get(new GetLocationConsentQuery(memberId)).revision();
	}
}
