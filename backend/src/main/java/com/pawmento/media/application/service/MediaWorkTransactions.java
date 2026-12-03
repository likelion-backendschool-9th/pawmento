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
  private final LockMediaForDeletionPort deletionLock;
  private final SaveMediaAssetPort save;
  private final StoreMediaLocationPort locations;
  private final InspectReportSnapshotPort reportSnapshots;
  private final DeleteMediaFilesPort files;
  private final DeleteMediaUploadPort temporary;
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
      locations.replace(a.getId(), a.acceptLocationCandidate(candidate));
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

  // 자산 행을 잠근 트랜잭션에서 배타 권고 잠금을 기다리지 않고 시도한다. 잠금이 바쁘면 작업을 미룬다.
  // 잠금을 얻으면 신고 참조에 따라 파일을 보존하거나, 잠금을 쥔 같은 트랜잭션 안에서 지운다.
  // 커밋 실패로 DELETING에 남은 작업을 재시도할 때 deleteAll은 이미 지워진 파일을 무시한다.
  @Transactional
  public void delete(MediaWork work) {
    var asset = load.findForUpdate(work.assetId()).orElseThrow(MediaAssetNotFoundException::new);
    if (!jobs.owns(work)) return;
    if (asset.getStatus() != MediaUploadStatus.DELETING)
      throw new IllegalStateException("DELETE_STATE");
    if (!deletionLock.tryLockExclusive(asset.getId())) {
      jobs.deferDeletion(work, clock.instant());
      return;
    }
    // 배타 잠금을 얻기 전에 막 커밋된 신고도 볼 수 있도록 별도 SQL 문장에서 참조를 확인한다.
    if (reportSnapshots.isInReportSnapshot(asset.getId())) {
      temporary.delete(asset.getTemporaryStorageKey());
      asset.deletedKeepingFiles(clock.instant());
    } else {
      files.deleteAll(
          asset.getTemporaryStorageKey(),
          asset.getVerified() == null ? null : asset.getVerified().storageKey());
      asset.deleted(clock.instant());
    }
    save.save(asset);
    locations.replace(asset.getId(), Optional.empty());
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
