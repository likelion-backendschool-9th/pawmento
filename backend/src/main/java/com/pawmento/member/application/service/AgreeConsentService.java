package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.LocationRevocationInProgressException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.AgreeConsentCommand;
import com.pawmento.member.application.port.in.AgreeConsentUseCase;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.RecordConsentPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.ConsentItem;
import com.pawmento.member.domain.LocationRevocationStatus;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AgreeConsentService implements AgreeConsentUseCase {

	private final LoadMemberPort loadMemberPort;

	private final SaveMemberPort saveMemberPort;

	private final RecordConsentPort recordConsentPort;

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	private final Clock clock;

	// #506-S9 가입 때와 같은 규칙(S3 400, S4 409)으로 확인하고, 회원의 동의 버전과 이력을 한 트랜잭션에 남긴다
	@Override
	@Transactional
	public void agree(AgreeConsentCommand command) {
		Set<ConsentItem> agreed = ConsentAgreement.check(command.version(), command.agreed());
		// 잠그고 읽어 그 사이 커밋된 탈퇴를 덮지 않는다. 탈퇴가 먼저 끝났으면 동의를 저장하지 않는다 (#532 리뷰)
		Member member = loadMemberPort.loadForConsent(command.memberId()).orElseThrow(MemberNotFoundException::new);
		if (member.isWithdrawn()) {
			throw new MemberNotFoundException();
		}
		// 위치 동의를 함께 켜는 약관 재동의도 전체 철회의 파기가 끝나기 전에는 받지 않는다.
		// 위치 동의만 하는 LocationConsentService.agree와 같은 규칙이다 (#597-S5, #816 리뷰)
		if (agreed.contains(ConsentItem.LOCATION)
				&& loadLocationRevocationPort.latestStatus(member.getId()) == LocationRevocationStatus.PROCESSING) {
			throw new LocationRevocationInProgressException();
		}
		Instant now = Instant.now(clock);
		ConsentAgreement.apply(member, agreed);
		// 동의를 기다리던 회원은 처음 필수 동의를 마친 이 시각에 가입을 마친다. 재동의는 처음 시각을 바꾸지 않는다 (#751-R1, #815)
		member.completePendingSignup(now);
		saveMemberPort.save(member);
		recordConsentPort.record(member.getId(), agreed, now);
	}
}
