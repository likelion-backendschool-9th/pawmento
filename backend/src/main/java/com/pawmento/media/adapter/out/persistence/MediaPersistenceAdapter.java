package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaPersistenceAdapter
    implements SaveMediaAssetPort,
        LoadMediaAssetPort,
        LoadMediaOwnershipPort,
        LockMediaAssetPort,
        LockMediaForDeletionPort,
        CheckMediaQuotaPort,
        FindMediaCleanupPort,
        CheckMediaStorageReferencePort,
        EnqueueMediaValidationPort,
        MediaWorkQueuePort,
        StoreMediaLocationPort,
        LoadMediaLocationPort,
        SaveMediaLocationAddressPort,
        ClassifyMediaPersistenceFailurePort {
  private final MediaAssetJpaRepository repository;
  private final EntityManager entityManager;
  private final MediaValidationJobJpaRepository jobs;
  private final MediaPolicy policy;
  private final MediaAssetLocationJpaRepository locations;

  @Override
  public Optional<MediaLocationCandidate> findLocation(Long assetId) {
    return MediaPersistenceOperations.execute(
        () -> locations.findById(assetId).map(MediaAssetLocationJpaEntity::toDomain));
  }

  @Override
  public void replace(Long assetId, Optional<MediaLocationCandidate> candidate) {
    MediaPersistenceOperations.execute(
        () -> {
          if (candidate.isPresent())
            locations.saveAndFlush(
                MediaAssetLocationJpaEntity.from(assetId, candidate.orElseThrow()));
          else {
            locations.deleteById(assetId);
            locations.flush();
          }
        });
  }

  @Override
  public boolean saveAddress(Long assetId, long consentRevision, String placeName) {
    return MediaPersistenceOperations.execute(
        () -> locations.savePlaceName(assetId, consentRevision, placeName) == 1);
  }

  @Override
  public boolean isTransientFailure(Throwable failure) {
    return MediaPersistenceOperations.isTransientFailure(failure);
  }

  @Override
  public List<MediaOwnership> loadOwnership(List<Long> ids) {
    if (ids.isEmpty()) return List.of();
    return MediaPersistenceOperations.execute(
        () ->
            repository.findOwnership(ids).stream()
                .map(
                    v ->
                        new MediaOwnership(
                            v.getId(), v.getUploaderMemberId(), v.getPetId(), v.getPurpose()))
                .toList());
  }

  @Override
  public MediaAsset save(MediaAsset asset) {
    return MediaPersistenceOperations.execute(
        () -> {
          return repository.saveAndFlush(MediaAssetJpaEntity.from(asset)).toDomain();
        });
  }

  @Override
  public List<MediaAsset> findAll(List<Long> ids) {
    if (ids.isEmpty()) return List.of();
    return MediaPersistenceOperations.execute(
        () -> repository.findAllById(ids).stream().map(MediaAssetJpaEntity::toDomain).toList());
  }

  @Override
  public Optional<MediaAsset> findById(Long id) {
    return MediaPersistenceOperations.execute(
        () -> {
          return repository.findById(id).map(MediaAssetJpaEntity::toDomain);
        });
  }

  @Override
  public Optional<MediaAsset> findForUpdate(Long id) {
    return MediaPersistenceOperations.execute(
        () -> {
          return repository
              .findForUpdate(id)
              .map(
                  row -> {
                    entityManager.refresh(row, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
                    return row.toDomain();
                  });
        });
  }

  @Override
  public void lockMember(Long memberId) {
    MediaPersistenceOperations.execute(
        () -> {
          // PostgreSQL 트랜잭션 잠금: 같은 업로더의 동시 세션 생성이 건수 제한을 우회하지 못한다.
          entityManager
              .createNativeQuery(
                  "select 1 from (select pg_advisory_xact_lock(hashtextextended('media-upload:' ||"
                      + " cast(:memberId as text), 0))) as locked",
                  Integer.class)
              .setParameter("memberId", memberId)
              .getSingleResult();
        });
  }

  @Override
  public boolean tryLockExclusive(Long assetId) {
    return MediaPersistenceOperations.execute(
        () ->
            (Boolean) entityManager
                .createNativeQuery(
                    "select pg_try_advisory_xact_lock(hashtextextended('report-media:' ||"
                        + " cast(:assetId as text), 0))",
                    Boolean.class)
                .setParameter("assetId", assetId)
                .getSingleResult());
  }

  @Override
  public long countOpenUploads(Long memberId, Instant now) {
    return MediaPersistenceOperations.execute(
        () -> {
          return repository.countOpen(
              memberId, now, MediaUploadStatus.PENDING, MediaUploadStatus.REJECTED);
        });
  }

  public List<Long> candidates(Instant now, int limit) {
    return MediaPersistenceOperations.execute(
        () -> {
          return entityManager
              .createQuery(
                  "select a.id from MediaAssetJpaEntity a where (a.status='PENDING' and"
                      + " a.expiresAt<=:now) or (a.status='UPLOADING' and"
                      + " a.updatedAt<=:uploadCutoff) or (a.status='READY' and a.referenceCount=0"
                      + " and a.unattachedExpiresAt<=:now) or a.status='REJECTED' order by a.id",
                  Long.class)
              .setParameter("now", now)
              .setParameter("uploadCutoff", now.minus(policy.uploadTimeout()))
              .setMaxResults(limit)
              .getResultList();
        });
  }

  @Override
  public List<Long> retainedAfter(long afterId, int limit) {
    return MediaPersistenceOperations.execute(
        () ->
            entityManager
                .createQuery(
                    "select a.id from MediaAssetJpaEntity a where a.id > :afterId"
                        + " and a.status='DELETED' and a.filesRetainedAt is not null order by a.id",
                    Long.class)
                .setParameter("afterId", afterId)
                .setMaxResults(limit)
                .getResultList());
  }

  public boolean contains(String key) {
    return MediaPersistenceOperations.execute(
        () -> {
          Long assets =
              entityManager
                  .createQuery(
                      "select count(a) from MediaAssetJpaEntity a"
                          + " where (a.status<>'DELETED' and a.temporaryStorageKey=:key)"
                          + " or ((a.status<>'DELETED' or a.filesRetainedAt is not null)"
                          + " and a.verified.storageKey=:key)",
                      Long.class)
                  .setParameter("key", key)
                  .getSingleResult();
          if (assets > 0) return true;
          return entityManager
                  .createQuery(
                      "select count(j) from MediaValidationJobJpaEntity j where j.token=:key and"
                          + " j.status in ('RUNNING','RETRY')",
                      Long.class)
                  .setParameter("key", key)
                  .getSingleResult()
              > 0;
        });
  }

  public void enqueue(Long id, Instant now) {
    MediaPersistenceOperations.execute(
        () -> jobs.saveAndFlush(MediaValidationJobJpaEntity.from(MediaJob.pending(id, now))));
  }

  public Optional<MediaWork> claim(Instant now) {
    return MediaPersistenceOperations.execute(
        () -> {
          var list =
              entityManager
                  .createNativeQuery(
                      "select * from media_validation_jobs where ((status in ('PENDING','RETRY')"
                          + " and (next_attempt_at is null or next_attempt_at<=:now)) or"
                          + " (status='RUNNING' and lease_until<=:now)) order by requested_at limit"
                          + " 1 for update skip locked",
                      MediaValidationJobJpaEntity.class)
                  .setParameter("now", now)
                  .getResultList();
          if (list.isEmpty()) return Optional.empty();
          var entity = (MediaValidationJobJpaEntity) list.getFirst();
          var job = entity.toDomain();
          var work = job.claim(now, UUID.randomUUID().toString(), policy);
          entity.copy(job);
          return Optional.of(work);
        });
  }

  private MediaValidationJobJpaEntity lockedJob(Long id) {
    return entityManager.find(
        MediaValidationJobJpaEntity.class, id, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
  }

  public boolean owns(MediaWork work) {
    return MediaPersistenceOperations.execute(
        () -> {
          var entity = lockedJob(work.assetId());
          return entity != null && entity.toDomain().owns(work);
        });
  }

  public void complete(MediaWork work) {
    updateOwnedJob(work, MediaJob::complete);
  }

  @Override
  public void deferDeletion(MediaWork work, Instant now) {
    updateOwnedJob(work, job -> job.deferDeletion(now));
  }

  public void fail(MediaWork work, Instant now, String error, boolean retryable) {
    updateOwnedJob(work, job -> job.fail(now, error, retryable, policy));
  }

  private void updateOwnedJob(MediaWork work, Consumer<MediaJob> update) {
    MediaPersistenceOperations.execute(
        () -> {
          var entity = lockedJob(work.assetId());
          if (entity == null) return;
          var job = entity.toDomain();
          if (!job.owns(work)) return;
          update.accept(job);
          entity.copy(job);
        });
  }

  public void enqueueDeletion(Long id, Instant now) {
    MediaPersistenceOperations.execute(
        () -> {
          var entity = lockedJob(id);
          var job = entity == null ? MediaJob.pending(id, now) : entity.toDomain();
          job.scheduleDeletion(now);
          if (entity == null) jobs.saveAndFlush(MediaValidationJobJpaEntity.from(job));
          else entity.copy(job);
        });
  }
}
