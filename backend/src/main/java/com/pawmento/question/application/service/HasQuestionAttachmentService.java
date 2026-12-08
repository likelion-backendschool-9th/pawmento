package com.pawmento.question.application.service;

import com.pawmento.question.application.port.in.HasQuestionAttachmentQuery;
import com.pawmento.question.application.port.in.HasQuestionAttachmentUseCase;
import com.pawmento.question.application.port.out.QuestionAttachmentsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class HasQuestionAttachmentService implements HasQuestionAttachmentUseCase {
  private final QuestionAttachmentsPort links;

  @Override
  @Transactional(readOnly = true)
  public boolean exists(HasQuestionAttachmentQuery query) {
    return links.existsByAssetId(query.assetId());
  }

  @Override
  @Transactional(readOnly = true)
  public long countByAssetId(Long assetId) {
    return links.countByAssetId(assetId);
  }
}
