package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.HasDiaryAttachmentQuery;
import com.pawmento.diary.application.port.in.HasDiaryAttachmentUseCase;
import com.pawmento.diary.application.port.out.DiaryAttachmentsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HasDiaryAttachmentService implements HasDiaryAttachmentUseCase {
  private final DiaryAttachmentsPort attachments;

  @Override
  @Transactional(readOnly = true)
  public boolean exists(HasDiaryAttachmentQuery query) {
    return attachments.existsByAssetId(query.assetId());
  }

  @Override
  @Transactional(readOnly = true)
  public long countByAssetId(Long assetId) {
    return attachments.countByAssetId(assetId);
  }
}
