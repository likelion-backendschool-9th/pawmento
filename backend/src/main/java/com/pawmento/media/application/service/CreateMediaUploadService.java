package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.LoadUploaderLocationConsentPort;
import com.pawmento.media.application.port.out.LockMediaMemberLocationPort;
import com.pawmento.media.domain.MediaPurpose;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CreateMediaUploadService implements CreateMediaUploadUseCase {
  private final CreateMediaUploadTransaction writer;
  private final LoadUploaderLocationConsentPort uploaderConsent;
  private final LockMediaMemberLocationPort memberGate;

  // 화면이 사진별 동의를 보내지 않은 다이어리 첨부는 회원 위치 동의로 사진 위치 기록 여부를 정한다(#678-R1).
  // 이 업로드는 회원 위치 게이트 안에서 동의 세대를 읽고, 업로드 트랜잭션에서 같은지 다시 본다. 그래서 전체 철회 수락보다
  // 먼저 커밋된 업로드는 철회 작업의 사진 파기 범위에 들고, 수락 뒤 이전 세대로 위치 동의를 기록하는 업로드는 없다 (#597 경합 3, #776)
  @Override
  @Transactional(propagation = Propagation.NEVER)
  public GetMediaUploadResult create(CreateMediaUploadCommand c) {
    if (c.locationConsent() != null || !MediaPurpose.DIARY_ATTACHMENT.name().equals(c.purpose()))
      return writer.create(c, null);
    return memberGate.execute(
        c.memberId(), () -> writer.create(c, uploaderConsent.load(c.memberId())));
  }
}
