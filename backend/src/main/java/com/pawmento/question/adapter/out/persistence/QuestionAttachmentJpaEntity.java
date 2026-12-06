package com.pawmento.question.adapter.out.persistence;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "question_answer_attachment")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class QuestionAttachmentJpaEntity {
  @EmbeddedId private QuestionAttachmentId id;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  static QuestionAttachmentJpaEntity from(Long parentId, Long assetId, int order) {
    var row = new QuestionAttachmentJpaEntity();
    row.id = new QuestionAttachmentId(parentId, assetId);
    row.sortOrder = order;
    return row;
  }
}
