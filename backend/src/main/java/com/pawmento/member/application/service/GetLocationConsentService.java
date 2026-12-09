package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentResult;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.ConsentPolicy;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 위치정보 동의 여부와 지금 약관 버전을 돌려준다. 잠그지 않고 동의가 없어도 예외를 던지지 않는다.
// 동의 확인 스위치(consent-gate)와 관계없이 지금 상태를 돌려준다. 세션 뒤 철회와의 경합은 철회 저널(#597)이 맡는다 (#678 리뷰)
@Service
@RequiredArgsConstructor
public class GetLocationConsentService implements GetLocationConsentUseCase {

	private final LoadMemberPort loadMemberPort;

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	@Override
	@Transactional(readOnly = true)
	public GetLocationConsentResult get(GetLocationConsentQuery query) {
		Member member = loadMemberPort.loadById(query.memberId()).orElseThrow(MemberNotFoundException::new);
		return new GetLocationConsentResult(!member.needsLocationConsent(),
				ConsentPolicy.itemVersion(ConsentItem.LOCATION), member.getLocationConsentRevision(),
				loadLocationRevocationPort.latestStatus(member.getId()), member.getLastLocationRevokedAt(),
				member.getLastLocationRevokedRevision());
	}
}
