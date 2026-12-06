package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class RevokeDiaryLocationConsentService implements RevokeDiaryLocationConsentUseCase {
  private final LocationDisclosureGatePort gate;
  private final RevokeDiaryLocationConsentTransaction writer;
  private final DiaryMediaPort media;
  private final LockDiaryMemberLocationPort memberGate;

  @Transactional(propagation = Propagation.NEVER)
  // 사진별 철회도 전체 철회와 같은 잠금 순서(회원 위치 게이트 → 반려동물 게이트)를 지킨다 (#597 경합 8, #776)
  public void revoke(RevokeDiaryLocationConsentCommand c) {
    memberGate.execute(
        c.memberId(),
        () ->
            gate.execute(
                c.petId(),
                () -> {
                  boolean changed = writer.revoke(c);
                  if (changed) media.cancelRevokedUpload(c.memberId(), c.petId(), c.assetId());
                  return null;
                }));
  }
}
