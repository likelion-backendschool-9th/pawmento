package com.pawmento.diary.adapter.out.member;

import org.springframework.stereotype.Component;

import com.pawmento.diary.application.port.out.RecordDiaryLocationUsagePort;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Purpose;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Recipient;
import com.pawmento.member.application.port.in.RecordLocationUsageCommand.Source;
import com.pawmento.member.application.port.in.RecordLocationUsageUseCase;

import lombok.RequiredArgsConstructor;

// 다이어리 위치 저장을 member의 확인자료로 남긴다. member의 입력 포트만 부른다 (#510-R3)
@Component
@RequiredArgsConstructor
class DiaryLocationUsageAdapter implements RecordDiaryLocationUsagePort {

  private final RecordLocationUsageUseCase recordLocationUsageUseCase;

  @Override
  public void recordDiaryLocation(Long memberId, boolean photo) {
    recordLocationUsageUseCase.record(new RecordLocationUsageCommand(
        memberId, Purpose.DIARY_LOCATION, photo ? Source.PHOTO : Source.MANUAL, Recipient.OPERATOR, null));
  }
}
