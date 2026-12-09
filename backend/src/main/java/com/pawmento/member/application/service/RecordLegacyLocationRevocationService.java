package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.RecordLegacyLocationRevocationUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.SaveLegacyLocationRevocationReceiptPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
class RecordLegacyLocationRevocationService implements RecordLegacyLocationRevocationUseCase {

	private final LoadMemberPort loadMemberPort;
	private final SaveLegacyLocationRevocationReceiptPort receipts;
	private final Clock clock;

	// #597-S6·S10 대조 기록은 호출자의 충돌 응답 처리와 별개로 커밋한다.
	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public UUID record(Long memberId) {
		Instant receivedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
		loadMemberPort.loadForShare(memberId)
			.filter(member -> !member.isWithdrawn())
			.orElseThrow(MemberNotFoundException::new);

		UUID receiptId = UUID.randomUUID();
		receipts.insertUnmatched(receiptId, memberId, receivedAt);
		return receiptId;
	}
}
