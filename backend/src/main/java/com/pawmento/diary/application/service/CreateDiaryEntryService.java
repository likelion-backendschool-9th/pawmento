package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.LocationDisclosureGatePort;
import com.pawmento.diary.application.port.out.LockDiaryMemberLocationPort;
import com.pawmento.diary.application.port.out.RequireDiaryLocationConsentPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class CreateDiaryEntryService implements CreateDiaryEntryUseCase {
  private final CreateDiaryEntryTransaction writer;
  private final DiaryLocationPreparation preparation;
  private final LocationDisclosureGatePort gate;
  private final LockDiaryMemberLocationPort memberGate;
  private final RequireDiaryLocationConsentPort consent;

  // 위치를 쓰는 저장(AUTO·MANUAL)은 회원 위치 게이트 → 반려동물 게이트 순서로 잡는다. 게이트 안에서 처음 읽은 동의 세대를
  // 네이버 전송과 저장 트랜잭션 직전에 다시 확인해, 그 사이 철회된 이전 세대 위치가 저장·전송되지 않게 한다 (#597 경합 6~8, #776)
  @Override
  @Transactional(propagation = Propagation.NEVER)
  public GetDiaryEntryResult create(CreateDiaryEntryCommand c) {
    if (!DiaryWritePolicy.writesLocation(c.features(), null)) return write(c, null);
    return memberGate.execute(
        c.memberId(),
        () -> {
          long revision = consent.revision(c.memberId());
          return c.features().location().kind() == DiaryLocationChange.Kind.AUTO
              ? gate.execute(c.petId(), () -> write(c, revision))
              : write(c, revision);
        });
  }

  private GetDiaryEntryResult write(CreateDiaryEntryCommand c, Long revision) {
    var features = preparation.create(c, revision);
    if (features.expectedLocations() != null) gate.requireHealthy();
    return writer.create(
        new CreateDiaryEntryCommand(
            c.memberId(), c.petId(), c.content(), c.recordedDate(), features, c.title()),
        revision);
  }
}
