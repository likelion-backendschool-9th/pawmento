package com.pawmento.diary.adapter.out.member;

import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Component;

import com.pawmento.diary.application.port.out.RecordDiaryLocationUsagePort;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Purpose;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Recipient;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Source;
import com.pawmento.member.application.port.in.RecordLocationUsageUseCase;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordProvidedLocationUsageUseCase;

import lombok.RequiredArgsConstructor;

// 다이어리 위치 저장과 장소 이름 확인을 member의 확인자료로 남긴다. member의 입력 포트만 부른다 (#510-R3)
@Component
@RequiredArgsConstructor
class DiaryLocationUsageAdapter implements RecordDiaryLocationUsagePort {

  private final RecordLocationUsageUseCase recordLocationUsageUseCase;
  private final RecordProvidedLocationUsageUseCase recordProvidedLocationUsageUseCase;

  @Override
  public void recordDiaryLocation(Long memberId, boolean photo) {
    recordLocationUsageUseCase.record(new RecordLocationUsageCommand(
        memberId, Purpose.DIARY_LOCATION, photo ? Source.PHOTO : Source.MANUAL, Recipient.OPERATOR, null));
  }

  // 네이버에 보내기 전에 별도 트랜잭션으로 남긴다. 보낸 뒤 실패해도 보내려 한 사실은 남는다 (#678-S2, #510-S4)
  @Override
  public void recordAddressLookup(Long memberId, boolean photo) {
    recordProvidedLocationUsageUseCase.recordProvided(new RecordProvidedLocationUsageCommand(List.of(
        new RecordLocationUsageCommand(
            memberId, Purpose.ADDRESS_LOOKUP, photo ? Source.PHOTO : Source.MANUAL, Recipient.NAVER, null))));
  }

  // 위치 주인마다 가족 표시 한 줄을 남긴다. 한 응답의 기록을 한 번에 따로 커밋하고, 하루 한 줄은 member가 맞춘다 (#510-S6)
  @Override
  public void recordFamilyView(Long viewerId, Collection<ViewedLocation> locations) {
    recordProvidedLocationUsageUseCase.recordProvided(new RecordProvidedLocationUsageCommand(locations.stream()
        .map(location -> new RecordLocationUsageCommand(location.ownerId(), Purpose.FAMILY_VIEW,
            location.photo() ? Source.PHOTO : Source.MANUAL, Recipient.FAMILY, viewerId))
        .toList()));
  }
}
