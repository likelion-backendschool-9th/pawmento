package com.pawmento.media.application.service;

import com.pawmento.global.exception.StorageUnavailableException;
import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.exception.MediaConcurrentModificationException;
import com.pawmento.media.application.exception.MediaLocationPersistenceUnavailableException;
import com.pawmento.media.application.exception.MediaProcessUnavailableException;
import com.pawmento.media.application.exception.MediaValidationFailedException;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProcessMediaWorkService implements ProcessMediaWorkUseCase {
  private final MediaWorkTransactions transactions;
  private final LoadMediaAssetPort load;
  private final ValidateMediaFilePort validator;
  private final DeleteMediaFilesPort deletion;
  private final DeleteMediaUploadPort temporary;
  private final InspectMediaReferencesPort references;

  public boolean processNext() {
    var next = transactions.claim();
    if (next.isEmpty()) return false;
    var w = next.get();
    try {
      var a = load.findById(w.assetId()).orElseThrow(MediaAssetNotFoundException::new);
      if (w.kind().equals("DELETE")) {
        if (a.getStatus() != MediaUploadStatus.DELETING)
          throw new IllegalStateException("DELETE_STATE");
        if (references.isReferenced(a.getId()))
          throw new IllegalStateException("DELETE_REFERENCED");
        deletion.deleteAll(
            a.getTemporaryStorageKey(),
            a.getVerified() == null ? null : a.getVerified().storageKey());
        transactions.deleted(w);
      } else {
        if (a.getStatus() == MediaUploadStatus.PROCESSING) {
          try {
            var v = validator.validate(a, w.token());
            if (!transactions.success(w, v.media(), v.location())) return true;
          } catch (MediaValidationFailedException e) {
            if (!transactions.rejected(w, e.reason())) return true;
          }
        }
        // Deletion failure is retried without decoding again once READY/REJECTED is durable.
        temporary.delete(a.getTemporaryStorageKey());
        transactions.cleaned(a.getId());
        transactions.finished(w);
      }
    } catch (RuntimeException e) {
      if (w.kind().equals("VALIDATE")
          && w.attempt() >= 3
          && e instanceof MediaProcessUnavailableException processFailure
          && processFailure.budgetRetryCandidate()) {
        var d = processFailure.diagnostic();
        log.warn(
            "MEDIA_VALIDATION_BUDGET_RETRY assetId={} attempt={} stage={} reason={} exitCode={}"
                + " cpuLimitSeconds={} timeoutSeconds={} elapsedMillis={} cpuMillis={}",
            w.assetId(),
            w.attempt(),
            d.stage(),
            d.reason(),
            d.exitCode(),
            d.cpuLimitSeconds(),
            d.timeoutSeconds(),
            d.elapsedMillis(),
            d.cpuMillis());
      }
      if (e instanceof MediaLocationPersistenceUnavailableException) {
        log.error(
            "Media work failed: assetId={}, kind={}, attempt={}, failureType={}",
            w.assetId(),
            w.kind(),
            w.attempt(),
            e.getClass().getSimpleName());
      } else {
        log.error(
            "Media work failed: assetId={}, kind={}, attempt={}",
            w.assetId(),
            w.kind(),
            w.attempt(),
            e);
      }
      transactions.retry(
          w,
          e.getClass().getSimpleName(),
          e instanceof StorageUnavailableException
              || e instanceof MediaConcurrentModificationException);
    }
    return true;
  }
}
