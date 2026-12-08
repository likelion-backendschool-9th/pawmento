package com.pawmento.media.adapter.out.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "media_reconciliation_cursor")
class MediaReconciliationCursorJpaEntity {
  @Id private Integer id;
  private long afterId;
  private long revision;

  protected MediaReconciliationCursorJpaEntity() {}

  long afterId() {
    return afterId;
  }

  long revision() {
    return revision;
  }
}
