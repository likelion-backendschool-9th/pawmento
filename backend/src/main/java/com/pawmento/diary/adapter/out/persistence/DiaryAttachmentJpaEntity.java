package com.pawmento.diary.adapter.out.persistence;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "diary_attachments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class DiaryAttachmentJpaEntity {
  @EmbeddedId private DiaryAttachmentId id;

  @Column(name = "sort_order", nullable = false)
  private int sortOrder;

  static DiaryAttachmentJpaEntity from(Long parentId, Long assetId, int order) {
    var row = new DiaryAttachmentJpaEntity();
    row.id = new DiaryAttachmentId(parentId, assetId);
    row.sortOrder = order;
    return row;
  }
}
