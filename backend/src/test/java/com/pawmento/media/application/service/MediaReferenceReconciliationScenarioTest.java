package com.pawmento.media.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;

import com.pawmento.media.application.port.out.CountMediaReferencesPort;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.application.port.out.LockMediaAssetPort;
import com.pawmento.media.application.port.out.MediaReconciliationProgressPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.MediaPurpose;
import com.pawmento.media.domain.MediaUploadStatus;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@PawmentoSpringTest
class MediaReferenceReconciliationScenarioTest {
  private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");
  private long memberId;
  private long petId;

  @Autowired SaveMediaAssetPort save;
  @Autowired LoadMediaAssetPort load;
  @Autowired LockMediaAssetPort locks;
  @Autowired MediaReferenceReconciliationTransaction assetTransaction;
  @Autowired MediaReconciliationProgressPort progress;
  @Autowired PlatformTransactionManager transactions;
  @Autowired JdbcTemplate jdbc;
  @Autowired PetRegistrationPhotos profiles;
  @MockitoSpyBean CountMediaReferencesPort counts;

  @BeforeEach
  void registerPet() {
    String unique = UUID.randomUUID().toString();
    memberId = jdbc.queryForObject("""
        insert into member (email, nickname, tag, role, created_at)
        values (?, ?, '1013', 'USER', now()) returning id
        """, Long.class, unique + "@example.test", "보정" + unique.substring(0, 8));
    petId = profiles.createReadyPet(memberId, "보리", "DOG", LocalDate.of(2020, 1, 1)).petId();
  }

  @Test
  @DisplayName("#969-S1 #969-S2 #969-S4 실제 연결 수를 맞추고 파일 상태와 만료 시각을 유지한다")
  void correctsOnlyReferenceCount() {
    var under = ready(0);
    attach(under.getId(), newDiary());
    attach(under.getId(), newDiary());
    var over = ready(3);
    var pending = save.save(newAsset());
    attach(pending.getId(), newDiary());
    var matching = ready(0);

    assetTransaction.reconcile(under.getId());
    assetTransaction.reconcile(over.getId());
    assetTransaction.reconcile(pending.getId());
    assetTransaction.reconcile(matching.getId());

    assertThat(fresh(under).getReferenceCount()).isEqualTo(2);
    var corrected = fresh(over);
    assertThat(corrected.getReferenceCount()).isZero();
    assertThat(corrected.getStatus()).isEqualTo(MediaUploadStatus.READY);
    assertThat(corrected.getUnattachedExpiresAt()).isEqualTo(over.getUnattachedExpiresAt());
    assertThat(corrected.getVerified().storageKey()).isEqualTo(over.getVerified().storageKey());
    assertThat(fresh(pending).getStatus()).isEqualTo(MediaUploadStatus.PENDING);
    assertThat(fresh(pending).getReferenceCount()).isZero();
    assertThat(fresh(matching).getVersion()).isEqualTo(matching.getVersion());
  }

  @Test
  @DisplayName("#969-S3 첨부를 변경한 트랜잭션이 끝난 뒤 현재 연결 수를 읽는다")
  void countsAfterConcurrentAttachCommits() throws Exception {
    var asset = ready(0);
    var diary = newDiary();
    var locked = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      var writer = threads.submit(() -> new TransactionTemplate(transactions).executeWithoutResult(status -> {
        addReference(asset, diary);
        locked.countDown();
        await(release);
      }));
      try {
        await(locked);
        var started = new CountDownLatch(1);
        var reconciler = threads.submit(() -> {
          started.countDown();
          return assetTransaction.reconcile(asset.getId());
        });
        await(started);
        release.countDown();
        writer.get(10, TimeUnit.SECONDS);
        assertThat(reconciler.get(10, TimeUnit.SECONDS)).isNull();
      } finally {
        release.countDown();
      }
    }
    assertThat(fresh(asset).getReferenceCount()).isEqualTo(1);

    var correctionFirst = ready(2);
    var nextDiary = newDiary();
    var counting = new CountDownLatch(1);
    var writerStarted = new CountDownLatch(1);
    doAnswer(invocation -> {
      counting.countDown();
      await(writerStarted);
      return invocation.callRealMethod();
    }).when(counts).count(correctionFirst.getId(), MediaPurpose.DIARY_ATTACHMENT);
    try (var threads = Executors.newVirtualThreadPerTaskExecutor()) {
      var reconciler = threads.submit(() -> assetTransaction.reconcile(correctionFirst.getId()));
      await(counting);
      var writer = threads.submit(() -> {
        writerStarted.countDown();
        new TransactionTemplate(transactions).executeWithoutResult(status -> addReference(correctionFirst, nextDiary));
      });
      assertThat(reconciler.get(10, TimeUnit.SECONDS).actualCount()).isZero();
      writer.get(10, TimeUnit.SECONDS);
    }
    assertThat(fresh(correctionFirst).getReferenceCount()).isEqualTo(1);
  }

  @Test
  @DisplayName("#969-S5 #969-S6 묶음 실패를 격리하고 새 실행에서 DB 커서 뒤를 이어 보정한다")
  void resumesDespiteFailure() {
    var first = ready(1);
    var second = ready(1);
    for (int index = 2; index < 100; index++) ready(0);
    var last = ready(1);
    doThrow(new IllegalStateException()).when(counts).count(first.getId(), MediaPurpose.DIARY_ATTACHMENT);
    var original = progress.load();
    try {
      progress.advance(original, first.getId() - 1);
      var before = progress.load();
      new ReconcileMediaReferencesService(progress, assetTransaction).reconcileNextBatch();
      var after = progress.load();
      assertThat(after.afterId()).isEqualTo(last.getId() - 1);
      assertThat(fresh(last).getReferenceCount()).isEqualTo(1);
      assertThat(fresh(first).getReferenceCount()).isEqualTo(1);
      assertThat(fresh(second).getReferenceCount()).isZero();
      progress.advance(before, 0);
      assertThat(progress.load()).isEqualTo(after);

      new ReconcileMediaReferencesService(progress, assetTransaction).reconcileNextBatch();
      assertThat(fresh(last).getReferenceCount()).isZero();
      assertThat(progress.load().afterId()).isZero();
    } finally {
      progress.advance(progress.load(), original.afterId());
    }
  }

  private static void await(CountDownLatch latch) {
    try {
      if (!latch.await(10, TimeUnit.SECONDS)) throw new AssertionError("Timed out waiting for transaction");
    } catch (InterruptedException failure) {
      Thread.currentThread().interrupt();
      throw new AssertionError(failure);
    }
  }

  private MediaAsset newAsset() {
    return MediaAsset.create(memberId, petId, "DIARY_ATTACHMENT", "photo.jpg", "image/jpeg",
        1024, UUID.randomUUID().toString(), NOW);
  }

  private MediaAsset ready(int referenceCount) {
    var asset = newAsset();
    asset.begin(NOW);
    asset.received(new StoredUpload(1024, "a".repeat(64)), NOW);
    asset.validated(new VerifiedMedia(UUID.randomUUID().toString(), "image/jpeg", 1024,
        "a".repeat(64), null, 80, 40, 1024L), NOW);
    for (int index = 0; index < referenceCount; index++) asset.acquireReference(NOW);
    return save.save(asset);
  }

  private MediaAsset fresh(MediaAsset asset) {
    return load.findById(asset.getId()).orElseThrow();
  }

  private long newDiary() {
    return jdbc.queryForObject("""
        insert into diary_entries (pet_id, created_by, author_name_snapshot, content, title,
            recorded_date, created_at, updated_at, version)
        values (?, ?, '테스트', '기억', '제목', current_date, now(), now(), 0) returning id
        """, Long.class, petId, memberId);
  }

  private void addReference(MediaAsset asset, long diary) {
    var managed = locks.findForUpdate(asset.getId()).orElseThrow();
    attach(asset.getId(), diary);
    managed.acquireReference(NOW);
    save.save(managed);
  }

  private void attach(Long assetId, long diaryId) {
    jdbc.update("insert into diary_attachments (diary_id, asset_id, sort_order) values (?, ?, 0)",
        diaryId, assetId);
  }
}
