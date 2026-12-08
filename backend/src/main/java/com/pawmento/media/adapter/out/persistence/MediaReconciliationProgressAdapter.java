package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.application.port.out.MediaReconciliationProgressPort;
import jakarta.persistence.EntityManager;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
class MediaReconciliationProgressAdapter implements MediaReconciliationProgressPort {
  private static final int CURSOR_ID = 1;
  private final EntityManager entityManager;

  @Override
  @Transactional(readOnly = true)
  public Cursor load() {
    var row = entityManager.find(MediaReconciliationCursorJpaEntity.class, CURSOR_ID);
    return new Cursor(row.afterId(), row.revision());
  }

  @Override
  @Transactional(readOnly = true)
  public List<Long> assetIdsAfter(long afterId, int limit) {
    return entityManager
        .createQuery("select a.id from MediaAssetJpaEntity a where a.id > :afterId order by a.id", Long.class)
        .setParameter("afterId", afterId)
        .setMaxResults(limit)
        .getResultList();
  }

  @Override
  @Transactional
  public void advance(Cursor expected, long afterId) {
    entityManager
        .createQuery("""
            update MediaReconciliationCursorJpaEntity c
            set c.afterId = :afterId, c.revision = c.revision + 1
            where c.id = :id and c.revision = :revision
            """)
        .setParameter("id", CURSOR_ID)
        .setParameter("revision", expected.revision())
        .setParameter("afterId", afterId)
        .executeUpdate();
  }
}
