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
public class EditDiaryEntryService implements EditDiaryEntryUseCase {
  private final EditDiaryEntryTransaction writer;
  private final DiaryLocationPreparation preparation;
  private final LocationDisclosureGatePort gate;
  private final LockDiaryMemberLocationPort memberGate;
  private final RequireDiaryLocationConsentPort consent;

  // 사진 위치를 쓰거나 다시 고르는 저장(AUTO, 저장된 AUTO 유지)과 고른 위치(MANUAL)는 네이버 전송·위치 저장이 생길 수 있어
  // 회원 위치 게이트 → 반려동물 게이트 순서로 잡고, 게이트 안에서 처음 읽은 동의 세대를 전송·저장 직전에 다시 본다 (#776)
  @Override
  @Transactional(propagation = Propagation.NEVER)
  public GetDiaryEntryResult edit(EditDiaryEntryCommand c) {
    boolean disclosure = preparation.needsDisclosure(c);
    if (!disclosure && c.features().location().kind() != DiaryLocationChange.Kind.MANUAL)
      return write(c, null);
    return memberGate.execute(
        c.memberId(),
        () -> {
          long revision = consent.revision(c.memberId());
          return disclosure ? gate.execute(c.petId(), () -> write(c, revision)) : write(c, revision);
        });
  }

  private GetDiaryEntryResult write(EditDiaryEntryCommand c, Long revision) {
    var features = preparation.edit(c, revision);
    if (features.expectedLocations() != null) gate.requireHealthy();
    return writer.edit(
        new EditDiaryEntryCommand(
            c.memberId(),
            c.petId(),
            c.diaryId(),
            c.content(),
            c.recordedDate(),
            c.version(),
            features,
            c.titleChange()),
        revision);
  }
}
