package com.pawmento.question.application.port.in;

public interface HasQuestionAttachmentUseCase {
  boolean exists(HasQuestionAttachmentQuery query);

  long countByAssetId(Long assetId);
}
