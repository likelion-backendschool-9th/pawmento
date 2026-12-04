package com.pawmento.member.application.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.domain.LocationUsage;

// 확인자료 서비스들이 함께 쓰는 변환. 하루 한 줄의 날짜와 6개월 계산은 한국 시간으로 한다 (#510 Q2)
final class LocationUsages {

	static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

	private LocationUsages() {
	}

	static LocationUsage toDomain(RecordLocationUsageCommand command) {
		return new LocationUsage(command.memberId(),
				LocationUsage.Purpose.valueOf(command.purpose().name()),
				LocationUsage.Source.valueOf(command.source().name()),
				LocationUsage.Recipient.valueOf(command.recipient().name()), command.recipientMemberId());
	}

	static LocalDate day(Instant at) {
		return LocalDate.ofInstant(at, SEOUL);
	}
}
