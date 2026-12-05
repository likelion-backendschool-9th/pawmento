package com.pawmento.media;

import static org.assertj.core.api.Assertions.*;
import static com.pawmento.media.application.port.in.EraseMediaLocationUseCase.Result.*;

import com.pawmento.media.adapter.out.storage.MediaStorageProperties;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.in.ListMediaLocationErasureTargetsUseCase.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.application.service.MediaWorkTransactions;
import com.pawmento.media.domain.*;
import com.pawmento.media.support.ExifFixtures;
import com.pawmento.support.PawmentoSpringTest;
import java.io.*;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@PawmentoSpringTest
class MediaLocationErasureScenarioTest {
  @TempDir static Path storageRoot;

  // 전역 검증 큐에서 이 테스트의 작업만 가져오도록 임시 저장 경로와 별도 DB를 쓴다.
  @DynamicPropertySource
  static void storageProperties(DynamicPropertyRegistry registry) {
    registry.add("pawmento.media.root", storageRoot::toString);
  }

  @Autowired ListMediaLocationErasureTargetsUseCase targets;
  @Autowired EraseMediaLocationUseCase erasure;
  @Autowired SaveMediaAssetPort save;
  @Autowired LoadMediaAssetPort load;
  @Autowired StoreMediaLocationPort locations;
  @Autowired LoadMediaLocationPort candidates;
  @Autowired StoreMediaUploadPort uploads;
  @Autowired ReadMediaFilePort files;
  @Autowired WriteMediaFilePort writes;
  @Autowired MediaStorageProperties storage;
  @Autowired PlatformTransactionManager manager;
  @Autowired EnqueueMediaValidationPort enqueue;
  @Autowired MediaWorkTransactions transactions;
  @Autowired ValidateMediaFilePort validator;

  private TransactionTemplate tx() { return new TransactionTemplate(manager); }
  private Target target(MediaAsset a) {
    return targets.list(new Query(a.getUploaderMemberId(), a.getId() - 1, a.getId(), 1)).targets().getFirst();
  }
  private MediaAsset fresh(MediaAsset a) { return load.findById(a.getId()).orElseThrow(); }
  private MediaAsset pending(long member, long pet, boolean consent) {
    var a = MediaAsset.create(member, pet, "DIARY_ATTACHMENT", "photo.jpg", "image/jpeg",
        1024, UUID.randomUUID().toString(), Instant.now());
    if (consent) a.grantLocationConsent(MediaLocationConsent.POLICY_VERSION, Instant.now());
    return save.save(a);
  }
  private byte[] original() throws IOException {
    return ExifFixtures.image("image/jpeg", ExifFixtures.tiff(37.5, 127.5, ByteOrder.LITTLE_ENDIAN));
  }
  private MediaAsset processing(long member) throws Exception {
    var bytes = original();
    var a = MediaAsset.create(member, member + 1000, "DIARY_ATTACHMENT", "photo.jpg", "image/jpeg",
        bytes.length, UUID.randomUUID().toString(), Instant.now());
    a.grantLocationConsent(MediaLocationConsent.POLICY_VERSION, Instant.now());
    a.begin(Instant.now());
    a.received(uploads.store(a.getTemporaryStorageKey(), new ByteArrayInputStream(bytes),
        MediaAsset.MAX_FILE_BYTES), Instant.now());
    return save.save(a);
  }
  private MediaAsset ready(long member) throws Exception {
    var a = processing(member);
    byte[] pixels;
    try (var in = getClass().getResourceAsStream("/media/sample.jpg")) { pixels = in.readAllBytes(); }
    var key = UUID.randomUUID().toString();
    writes.write(key, "content", new ByteArrayInputStream(pixels), MediaAsset.MAX_FILE_BYTES);
    writes.write(key, "thumbnail", new ByteArrayInputStream(pixels), MediaAsset.MAX_FILE_BYTES);
    a.validated(new VerifiedMedia(key, "image/jpeg", pixels.length, "a".repeat(64),
        null, 80, 40, (long) pixels.length), Instant.now());
    a.acquireReference(Instant.now());
    a = save.save(a);
    final var asset = a;
    tx().executeWithoutResult(s -> locations.replace(asset.getId(), Optional.of(new MediaLocationCandidate(37.5, 127.5, 1))));
    return a;
  }
  private byte[] content(MediaAsset a, String variant) throws IOException {
    try (var in = files.open(a.getVerified().storageKey(), variant)) { return in.readAllBytes(); }
  }
  private EraseMediaLocationUseCase.Result erase(MediaAsset a) {
    var snapshot = target(a);
    return tx().execute(s -> erasure.erase(snapshot));
  }
  private EraseMediaLocationUseCase.Result clean(MediaAsset a) {
    var snapshot = target(a);
    return tx().execute(s -> erasure.cleanOriginal(snapshot));
  }

  @Test
  @DisplayName("#597-S1 사진 후보·동의를 파기하고 원본만 정리해 READY 사진·썸네일·첨부 참조를 보존한다")
  void erasesLocationButPreservesPhoto() throws Exception {
    var a = ready(64001);
    var pixels = content(a, "content"); var thumb = content(a, "thumbnail");
    assertThat(clean(a)).isEqualTo(NOT_REVOKED);
    assertThat(erase(a)).isEqualTo(ERASED);
    assertThat(candidates.findLocation(a.getId())).isEmpty();
    var revoked = fresh(a);
    assertThat(revoked.getLocationConsent().granted()).isFalse();
    assertThat(revoked.getLocationConsent().revision()).isEqualTo(2);
    assertThat(revoked.getStatus()).isEqualTo(MediaUploadStatus.READY);
    assertThat(revoked.getReferenceCount()).isEqualTo(1);
    assertThat(clean(a)).isEqualTo(CLEANED);
    assertThat(fresh(a).isTemporaryFileDeleted()).isTrue();
    assertThatThrownBy(() -> files.open(a.getTemporaryStorageKey(), "upload"))
        .isInstanceOf(com.pawmento.global.exception.StorageUnavailableException.class);
    assertThat(content(a, "content")).isEqualTo(pixels);
    assertThat(content(a, "thumbnail")).isEqualTo(thumb);
    assertThat(erase(a)).isEqualTo(ERASED);
    assertThat(clean(a)).isEqualTo(CLEANED);
    assertThat(fresh(a).getLocationConsent().revision()).isEqualTo(2);
  }

  @Test
  @DisplayName("#597-S2 [권한] 업로더별 상한·커서로 가족과 무관하게 찾고 타인·새 사진·변경된 대상은 보호한다")
  void scopesAndBoundsTargets() throws Exception {
    var a = ready(64002); var b = pending(64002, 764002, false);
    var other = ready(64003);
    var wrongPurpose = save.save(MediaAsset.create(64002L, 764002L, "PET_PROFILE", "p.jpg",
        "image/jpeg", 100, UUID.randomUUID().toString(), Instant.now()));
    var upper = targets.upperAssetId(64002L);
    var later = pending(64002, 864002, true);
    var first = targets.list(new Query(64002L, 0, upper, 1));
    assertThat(first.targets()).extracting(Target::assetId).containsExactly(a.getId());
    assertThat(first.hasMore()).isTrue();
    var second = targets.list(new Query(64002L, first.nextAfterAssetId(), upper, 1));
    assertThat(second.targets()).extracting(Target::assetId).containsExactly(b.getId());
    assertThat(second.hasMore()).isFalse();
    var stale = target(a);
    var changed = fresh(a); changed.acquireReference(Instant.now()); save.save(changed);
    assertThat(tx().<EraseMediaLocationUseCase.Result>execute(s -> erasure.erase(stale))).isEqualTo(STALE);
    assertThat(candidates.findLocation(a.getId())).isPresent();
    assertThat(tx().<EraseMediaLocationUseCase.Result>execute(s -> erasure.erase(new Target(other.getId(), 64002L, other.getVersion())))).isEqualTo(STALE);
    assertThat(tx().<EraseMediaLocationUseCase.Result>execute(s -> erasure.erase(new Target(wrongPurpose.getId(), 64002L, wrongPurpose.getVersion())))).isEqualTo(STALE);
    assertThat(candidates.findLocation(other.getId())).isPresent();
    assertThat(fresh(later).getLocationConsent().granted()).isTrue();
    assertThat(tx().<EraseMediaLocationUseCase.Result>execute(s -> erasure.erase(new Target(Long.MAX_VALUE, 64002L, 0)))).isEqualTo(ABSENT);
    assertThatThrownBy(() -> erasure.erase(target(a))).isInstanceOf(org.springframework.transaction.IllegalTransactionStateException.class);
  }

  @Test
  @DisplayName("#597-S3 [동시성] 늦은 검증 결과는 후보를 복원하지 않고 원본 사용 중에는 정리 완료로 반환하지 않는다")
  void lateValidationCannotRestoreCandidate() throws Exception {
    var a = processing(64004);
    tx().executeWithoutResult(s -> enqueue.enqueue(a.getId(), Instant.now()));
    var work = transactions.claim().orElseThrow();
    assertThat(work.assetId()).isEqualTo(a.getId());
    var validation = validator.validate(a, work.token());
    assertThat(validation.location()).isPresent();
    assertThat(erase(a)).isEqualTo(ERASED);
    assertThat(clean(a)).isEqualTo(CLEANUP_PENDING);
    try (var in = files.open(a.getTemporaryStorageKey(), "upload")) { assertThat(in.readAllBytes()).isEqualTo(original()); }
    assertThat(transactions.success(work, validation.media(), validation.location())).isTrue();
    assertThat(candidates.findLocation(a.getId())).isEmpty();
    assertThat(clean(a)).isEqualTo(CLEANED);
    transactions.finished(work);
    var pending = pending(64004, 764004, true);
    assertThat(erase(pending)).isEqualTo(ERASED);
    assertThat(fresh(pending).getStatus()).isEqualTo(MediaUploadStatus.DELETING);
    assertThatThrownBy(() -> fresh(pending).begin(Instant.now())).isInstanceOf(com.pawmento.media.domain.exception.MediaStateConflictException.class);
    assertThat(clean(pending)).isEqualTo(CLEANUP_PENDING);
    assertReceivingCancellation(false, 64006);
    assertReceivingCancellation(true, 64007);
  }

  private void assertReceivingCancellation(boolean commit, long member) throws Exception {
    var a = pending(member, member + 1000, true);
    a.begin(Instant.now()); a = save.save(a);
    final var asset = a;
    var started = new java.util.concurrent.CountDownLatch(1);
    var release = new java.util.concurrent.CountDownLatch(1);
    try (var executor = java.util.concurrent.Executors.newSingleThreadExecutor()) {
      var receiving = executor.submit(() -> uploads.store(asset.getTemporaryStorageKey(),
          new ByteArrayInputStream(new byte[1024]) {
            @Override public synchronized int read(byte[] b, int off, int len) {
              started.countDown();
              try {
                if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("receiver timeout");
              } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
              return super.read(b, off, len);
            }
          }, MediaAsset.MAX_FILE_BYTES));
      try {
        assertThat(started.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
        var snapshot = target(asset);
        tx().executeWithoutResult(status -> {
          assertThat(erasure.erase(snapshot)).isEqualTo(ERASED);
          if (!commit) status.setRollbackOnly();
        });
        release.countDown();
        if (commit) {
          assertThatThrownBy(() -> receiving.get(10, java.util.concurrent.TimeUnit.SECONDS))
              .hasCauseInstanceOf(com.pawmento.media.domain.exception.MediaStateConflictException.class);
          assertThat(fresh(asset).getLocationConsent().granted()).isFalse();
          assertThatThrownBy(() -> files.open(asset.getTemporaryStorageKey(), "upload"))
              .isInstanceOf(com.pawmento.global.exception.StorageUnavailableException.class);
        } else {
          assertThat(receiving.get(10, java.util.concurrent.TimeUnit.SECONDS).sizeBytes()).isEqualTo(1024);
          assertThat(fresh(asset).getLocationConsent().granted()).isTrue();
          try (var in = files.open(asset.getTemporaryStorageKey(), "upload")) { assertThat(in.readAllBytes()).hasSize(1024); }
        }
      } finally { release.countDown(); }
    }
  }

  @Test
  @DisplayName("#597-S4 [장애] 원본 파일 잠금으로 정리가 실패해도 철회는 유지하고 파일 잠금 해제 후 재시도한다")
  void storageFailureDoesNotUndoRevocation() throws Exception {
    var a = ready(64005); var pixels = content(a, "content");
    assertThat(erase(a)).isEqualTo(ERASED);
    var path = storage.root().resolve("tmp/uploads").resolve(a.getTemporaryStorageKey() + ".upload");
    try (var channel = FileChannel.open(path, StandardOpenOption.WRITE); var ignored = channel.lock()) {
      assertThatThrownBy(() -> clean(a)).isInstanceOf(com.pawmento.global.exception.StorageUnavailableException.class);
      assertThat(fresh(a).getLocationConsent().granted()).isFalse();
      assertThat(fresh(a).isTemporaryFileDeleted()).isFalse();
      assertThat(candidates.findLocation(a.getId())).isEmpty();
      assertThat(content(a, "content")).isEqualTo(pixels);
    }
    assertThat(clean(a)).isEqualTo(CLEANED);
    assertThat(content(a, "content")).isEqualTo(pixels);
  }
}
