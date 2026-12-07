package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import java.time.Clock;
import java.util.Objects;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
public class MediaLocationErasureService
    implements ListMediaLocationErasureTargetsUseCase, EraseMediaLocationUseCase {
  private final FindMediaLocationErasureTargetsPort targets;
  private final LockMediaAssetPort locks;
  private final SaveMediaAssetPort save;
  private final StoreMediaLocationPort locations;
  private final MediaWorkQueuePort jobs;
  private final CancelMediaUploadPort cancel;
  private final DeleteMediaUploadPort originals;
  private final DeleteMediaWorkspacesPort workspaces;
  private final Clock clock;

  @Override
  @Transactional(readOnly = true)
  public long upperAssetId(Long memberId) {
    ListMediaLocationErasureTargetsUseCase.requireMember(memberId);
    return targets.upperAssetId(memberId);
  }

  @Override
  @Transactional(readOnly = true)
  public Page list(Query query) {
    var rows = targets.find(query.uploaderMemberId(), query.afterAssetId(),
        query.throughAssetId(), query.limit() + 1);
    boolean more = rows.size() > query.limit();
    var page = rows.stream().limit(query.limit())
        .map(row -> new Target(row.assetId(), row.uploaderMemberId(), row.version())).toList();
    return new Page(page, page.isEmpty() ? query.afterAssetId() : page.getLast().assetId(), more);
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Result erase(Target target) {
    var asset = locks.findForUpdate(target.assetId()).orElse(null);
    var mismatch = mismatch(asset, target);
    if (mismatch != null) return mismatch;
    if (asset.revokeLocationConsent(clock.instant())) save.save(asset);
    // 이미 철회된 자산·미동의 레거시 행의 잔여 후보도 제거한다.
    locations.replace(asset.getId(), Optional.empty());
    if (asset.getStatus() == MediaUploadStatus.DELETING)
      jobs.enqueueDeletion(asset.getId(), clock.instant());
    if (asset.getLocationConsent().revokedAt() != null) {
      var key = asset.getTemporaryStorageKey();
      TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
        @Override public void afterCommit() { cancel.cancel(key); }
      });
    }
    return Result.ERASED;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Result cleanOriginal(Target target) {
    var asset = locks.findForUpdate(target.assetId()).orElse(null);
    var mismatch = mismatch(asset, target);
    if (mismatch != null) return mismatch;
    if (asset.getLocationConsent().granted()) return Result.NOT_REVOKED;
    // 검증/수신 작업이 원본·작업 파일을 사용하는 동안 완료로 판정하지 않는다.
    if (asset.getStatus() == MediaUploadStatus.PENDING
        || asset.getStatus() == MediaUploadStatus.UPLOADING
        || asset.getStatus() == MediaUploadStatus.PROCESSING
        || asset.getStatus() == MediaUploadStatus.DELETING) return Result.CLEANUP_PENDING;
    originals.delete(asset.getTemporaryStorageKey());
    if (!asset.isTemporaryFileDeleted()) {
      asset.temporaryRemoved(clock.instant());
      save.save(asset);
    }
    // 검증 중 프로세스가 끊겨 남은 작업 폴더(GPS가 든 복사본)까지 지워야 끝난다. 어느 자산 것인지 모르는 옛 폴더가 남았으면
    // 고아 파일 정리가 지울 때까지 기다린다 (#597-R5, #875 리뷰)
    return workspaces.deleteFor(asset.getId()) ? Result.CLEANED : Result.CLEANUP_PENDING;
  }

  private Result mismatch(MediaAsset asset, Target target) {
    if (asset == null) return Result.ABSENT;
    if (!Objects.equals(asset.getUploaderMemberId(), target.uploaderMemberId())
        || asset.getPurpose() != MediaPurpose.DIARY_ATTACHMENT
        || asset.getMediaType() != MediaType.IMAGE
        || !Objects.equals(asset.getVersion(), target.version())) return Result.STALE;
    return null;
  }
}
