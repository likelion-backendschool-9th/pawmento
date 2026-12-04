package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.RecordProvidedLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageUseCase;
import com.pawmento.member.application.port.out.SaveLocationUsagePort;
import com.pawmento.member.domain.LocationUsage;

import lombok.RequiredArgsConstructor;

// 조회가 끝난 뒤 응답을 돌려주기 전에 한 응답의 확인자료를 한 트랜잭션으로 따로 커밋한다(가족 표시, 내 위치, 주소 변환).
// 보낸 뒤 실패해도 보내려 한 사실은 남는 편이 안전하다 (#510-R1, #664·#667 리뷰)
@Service
@RequiredArgsConstructor
public class RecordProvidedLocationUsageService implements RecordProvidedLocationUsageUseCase {

	// 고유 키 순서로 넣는다. 두 요청이 같은 줄들을 반대 순서로 넣으면 on conflict do nothing이어도
	// 서로의 커밋을 기다리다 교착이 난다 (#667 리뷰)
	private static final Comparator<LocationUsage> KEY_ORDER = Comparator.comparing(LocationUsage::memberId)
		.thenComparing(LocationUsage::purpose)
		.thenComparing(LocationUsage::source)
		.thenComparing(LocationUsage::recipient)
		.thenComparing(usage -> usage.recipientMemberId() == null ? 0L : usage.recipientMemberId());

	private final SaveLocationUsagePort saveLocationUsagePort;

	private final Clock clock;

	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordProvided(RecordProvidedLocationUsageCommand command) {
		Instant now = Instant.now(clock);
		LocalDate day = LocationUsages.day(now);
		command.usages()
			.stream()
			.map(LocationUsages::toDomain)
			.sorted(KEY_ORDER)
			.forEach(usage -> saveLocationUsagePort.save(usage, now, day));
	}
}
