package com.pawmento.media.application.service;

import com.pawmento.media.application.exception.MediaAssetNotFoundException;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import java.time.Clock;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MediaWorkTransactions {
  private final MediaWorkQueuePort jobs;
  private final LockMediaAssetPort load;
  private final SaveMediaAssetPort save;
  private final StoreMediaLocationPort locations;
  private final Clock clock;
  private final com.pawmento.media.domain.MediaPolicy policy;

  @Transactional
  public Optional<MediaWork> claim() {
    return jobs.claim(clock.instant());
  }

  @Transactional
  public boolean success(
      MediaWork work, VerifiedMedia result, Optional<MediaLocationCandidate> candidate) {
    var a = load.findForUpdate(work.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    if (!jobs.owns(work)) return false;
    if (a.getStatus() == MediaUploadStatus.PROCESSING) {
      a.validated(result, clock.instant(), policy);
      save.save(a);
      locations.replace(
          a.getId(),
          candidate.filter(
              value ->
                  a.getPurpose() == MediaPurpose.DIARY_ATTACHMENT
                      && a.getMediaType() == MediaType.IMAGE
                      && a.getLocationConsent().granted()
                      && value.consentRevision() == a.getLocationConsent().revision()));
      return true;
    }
    return false;
  }

  @Transactional
  public boolean rejected(MediaWork work, String reason) {
    var a = load.findForUpdate(work.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    if (!jobs.owns(work)) return false;
    if (a.getStatus() != MediaUploadStatus.PROCESSING) return false;
    a.invalidMedia(reason, clock.instant());
    save.save(a);
    locations.replace(a.getId(), Optional.empty());
    return true;
  }

  @Transactional
  public void deleted(MediaWork work) {
    var a = load.findForUpdate(work.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    if (!jobs.owns(work)) return;
    a.deleted(clock.instant());
    save.save(a);
    locations.replace(a.getId(), Optional.empty());
    jobs.complete(work);
  }

  @Transactional
  public void finished(MediaWork work) {
    jobs.complete(work);
  }

  @Transactional
  public void retry(MediaWork work, String error, boolean retryable) {
    if (!jobs.owns(work)) return;
    jobs.fail(work, clock.instant(), error, retryable);
  }

  @Transactional
  public void cleaned(Long id) {
    var a = load.findForUpdate(id).orElseThrow(MediaAssetNotFoundException::new);
    if (a.getStatus() == MediaUploadStatus.READY || a.getStatus() == MediaUploadStatus.REJECTED) {
      a.temporaryRemoved(clock.instant());
      save.save(a);
    }
  }
}
