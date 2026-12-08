package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.ReconcileMediaReferencesUseCase;
import com.pawmento.media.application.port.out.MediaReconciliationProgressPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
class ReconcileMediaReferencesService implements ReconcileMediaReferencesUseCase {
  private static final int BATCH_SIZE = 100;

  private final MediaReconciliationProgressPort progress;
  private final MediaReferenceReconciliationTransaction transaction;

  @Override
  public void reconcileNextBatch() {
    var cursor = progress.load();
    var ids = progress.assetIdsAfter(cursor.afterId(), BATCH_SIZE);
    for (Long id : ids) {
      try {
        var result = transaction.reconcile(id);
        if (result == null) continue;
        if (result.corrected()) {
          log.info("Media {} {} reference count corrected from {} to {}",
              id, result.purpose(), result.previousCount(), result.actualCount());
        } else {
          log.warn("Media {} {} cannot reconcile references: stored={}, actual={}",
              id, result.purpose(), result.previousCount(), result.actualCount());
        }
      } catch (RuntimeException failure) {
        // Do not include query parameters or storage details in reconciliation logs.
        log.warn("Media {} reference reconciliation failed: {}", id, failure.getClass().getSimpleName());
      }
    }
    progress.advance(cursor, ids.size() < BATCH_SIZE ? 0 : ids.getLast());
  }
}
