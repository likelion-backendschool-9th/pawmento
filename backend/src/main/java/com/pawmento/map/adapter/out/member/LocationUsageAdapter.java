package com.pawmento.map.adapter.out.member;

import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.map.application.port.out.RecordLocationUsagePort;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Purpose;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Recipient;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Source;
import com.pawmento.member.application.port.in.RecordLocationUsageUseCase;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageUseCase;

import lombok.RequiredArgsConstructor;

/**
 * 지도의 위치 이용을 member의 확인자료로 남긴다. member의 입력 포트만 부른다 (#510-R3).
 * 산책은 기기 위치를 운영자 서버 안에서만 쓰므로 WALK_RECORD·DEVICE·OPERATOR다.
 * 위치정보 동의 확인 스위치(walk-location-consent)와 상관없이 늘 남긴다. 법이 정한 기록이라 끌 수 없어야 한다
 */
@Component
@RequiredArgsConstructor
class LocationUsageAdapter implements RecordLocationUsagePort {

	private final RecordLocationUsageUseCase recordLocationUsageUseCase;
	private final RecordProvidedLocationUsageUseCase recordProvidedLocationUsageUseCase;

	@Override
	public void recordWalk(Long memberId) {
		recordLocationUsageUseCase.record(
				new RecordLocationUsageCommand(memberId, Purpose.WALK_RECORD, Source.DEVICE, Recipient.OPERATOR, null));
	}

	// 핀 주인마다 가족 표시 한 줄을 남긴다. 한 응답의 기록을 한 번에 따로 커밋하고, 하루 한 줄은 member가 맞춘다 (#510-S6)
	@Override
	public void recordFamilyView(Long viewerId, Collection<ViewedPin> pins) {
		recordProvidedLocationUsageUseCase.recordProvided(new RecordProvidedLocationUsageCommand(pins.stream()
			.map(pin -> new RecordLocationUsageCommand(pin.ownerId(), Purpose.FAMILY_VIEW,
					pin.photo() ? Source.PHOTO : Source.MANUAL, Recipient.FAMILY, viewerId))
			.toList()));
	}

	// 기기 위치로 만든 영역을 운영자 서버 안에서만 쓴다. 하루 한 줄은 member가 맞춘다 (#510-S5)
	@Override
	public void recordNearMe(Long memberId) {
		recordProvidedLocationUsageUseCase.recordProvided(new RecordProvidedLocationUsageCommand(List.of(
				new RecordLocationUsageCommand(memberId, Purpose.NEAR_ME, Source.DEVICE, Recipient.OPERATOR, null))));
	}
}
