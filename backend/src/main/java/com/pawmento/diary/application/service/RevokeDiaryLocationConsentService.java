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

  @Transactional(propagation = Propagation.NEVER)
  public void revoke(RevokeDiaryLocationConsentCommand c) {
    gate.execute(
        c.petId(),
        () -> {
          boolean changed = writer.revoke(c);
          if (changed) media.cancelRevokedUpload(c.memberId(), c.petId(), c.assetId());
          return null;
        });
  }
}
