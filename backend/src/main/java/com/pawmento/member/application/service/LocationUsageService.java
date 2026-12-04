package com.pawmento.member.application.service;

import java.util.List;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.DeleteExpiredLocationUsageRecordsUseCase;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordLocationUsageUseCase;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageUseCase;
import com.pawmento.member.application.port.out.DeleteLocationUsagePort;
import com.pawmento.member.application.port.out.SaveLocationUsagePort;
import com.pawmento.member.domain.LocationUsage;

import lombok.RequiredArgsConstructor;

// 위치정보 이용·제공사실 확인자료의 기록과 6개월 정리 (#510-R1·R4)
@Service
@RequiredArgsConstructor
public class LocationUsageService
		implements RecordLocationUsageUseCase, RecordProvidedLocationUsageUseCase, DeleteExpiredLocationUsageRecordsUseCase {

	// 가족 표시를 하루 한 줄로 묶는 날짜와 6개월 계산은 한국 시간으로 한다 (#510 Q2)
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private final SaveLocationUsagePort saveLocationUsagePort;

	private final DeleteLocationUsagePort deleteLocationUsagePort;

	private final Clock clock;

	// 위치를 저장하는 요청의 트랜잭션 안에서만 부를 수 있다. 저장이 롤백되면 기록도 남지 않고, 기록이 실패하면 저장도 롤백된다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(RecordLocationUsageCommand command) {
		save(command, Instant.now(clock));
	}

	// 조회가 끝난 뒤 응답을 돌려주기 전에 한 응답의 기록을 한 트랜잭션으로 따로 커밋한다.
	// 보낸 뒤 실패해도 보내려 한 사실은 남는 편이 안전하다 (#510-R1, #664·#667 리뷰)
	@Override
	@Transactional(propagation = Propagation.REQUIRES_NEW)
	public void recordProvided(List<RecordLocationUsageCommand> commands) {
		Instant now = Instant.now(clock);
		commands.forEach(command -> save(command, now));
	}

	private void save(RecordLocationUsageCommand command, Instant now) {
		LocationUsage usage = new LocationUsage(command.memberId(),
				LocationUsage.Purpose.valueOf(command.purpose().name()),
				LocationUsage.Source.valueOf(command.source().name()),
				LocationUsage.Recipient.valueOf(command.recipient().name()), command.recipientMemberId());
		saveLocationUsagePort.save(usage, now, LocalDate.ofInstant(now, SEOUL));
	}

	@Override
	@Transactional
	public int deleteExpired() {
		Instant cutoff = Instant.now(clock).atZone(SEOUL).minusMonths(LocationUsage.RETENTION_MONTHS).toInstant();
		return deleteLocationUsagePort.deleteUsedBefore(cutoff);
	}
}
