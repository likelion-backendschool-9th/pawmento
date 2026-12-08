package com.pawmento.media.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import com.pawmento.media.application.exception.MediaContentLimitExceededException;
import com.pawmento.media.application.exception.MediaStorageUnavailableException;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.exception.InvalidMediaException;
import com.pawmento.media.domain.exception.MediaSizeLimitExceededException;
import java.io.ByteArrayInputStream;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class VolumeMediaUploadAdapterTest {
  private static final Instant NOW = Instant.parse("2026-11-17T00:00:00Z");

  @TempDir Path root;
  VolumeMediaUploadAdapter storage;

  @BeforeEach
  void init() throws Exception {
    storage = new VolumeMediaUploadAdapter(new MediaStorageProperties(root), key -> true);
    storage.initialize();
  }

  Path uploads() {
    return root.resolve("tmp/uploads");
  }

  @Test
  @DisplayName("#33-S15 실제 전송도 15MiB 경계만 받고 초과 파일은 남기지 않는다")
  void actualLimit() throws Exception {
    String key = UUID.randomUUID().toString();
    byte[] bytes = new byte[(int) MediaAsset.MAX_FILE_BYTES];
    assertThat(
            storage
                .store(key, new ByteArrayInputStream(bytes), MediaAsset.MAX_FILE_BYTES)
                .sizeBytes())
        .isEqualTo(bytes.length);
    String rejected = UUID.randomUUID().toString();
    assertThatThrownBy(
            () ->
                storage.store(
                    rejected,
                    new ByteArrayInputStream(new byte[bytes.length + 1]),
                    MediaAsset.MAX_FILE_BYTES))
        .isInstanceOf(MediaContentLimitExceededException.class);
    assertThat(uploads().resolve(rejected + ".upload")).doesNotExist();

    assertThat(declaredUpload(MediaAsset.MAX_FILE_BYTES).getDeclaredSizeBytes())
        .isEqualTo(MediaAsset.MAX_FILE_BYTES);
    assertThatThrownBy(() -> declaredUpload(MediaAsset.MAX_FILE_BYTES + 1))
        .isInstanceOf(MediaSizeLimitExceededException.class);
    assertThatThrownBy(() -> declaredUpload(0)).isInstanceOf(InvalidMediaException.class);
  }

  private MediaAsset declaredUpload(long size) {
    return MediaAsset.create(
        1L,
        2L,
        "DIARY_ATTACHMENT",
        "보리.png",
        "image/png",
        size,
        "12345678-1234-1234-1234-123456789abc",
        NOW);
  }

  @Test
  @DisplayName("#33-S17 임시 파일과 서비스본의 경로 순회·심볼릭 링크·덮어쓰기를 거부한다")
  void paths() throws Exception {
    assertThatThrownBy(() -> storage.store("../escape", new ByteArrayInputStream(new byte[1]), 10))
        .isInstanceOf(IllegalArgumentException.class);
    Path outside = Files.createDirectory(root.resolve("outside"));
    Path target = Files.writeString(outside.resolve("kept"), "original");
    String key = UUID.randomUUID().toString();
    Files.createSymbolicLink(uploads().resolve(key + ".upload"), target);
    assertThatThrownBy(() -> storage.store(key, new ByteArrayInputStream(new byte[] {1}), 10))
        .isInstanceOf(MediaStorageUnavailableException.class);
    assertThat(Files.readString(target)).isEqualTo("original");
    Files.delete(uploads().resolve(key + ".upload"));
    Files.delete(uploads());
    Files.createSymbolicLink(uploads(), outside);
    assertThatThrownBy(
            () ->
                storage.store(
                    UUID.randomUUID().toString(), new ByteArrayInputStream(new byte[] {1}), 10))
        .isInstanceOf(MediaStorageUnavailableException.class);
    try (var files = Files.list(outside)) {
      assertThat(files.map(Path::getFileName).toList()).containsExactly(Path.of("kept"));
    }

    String serviceKey = UUID.randomUUID().toString();
    storage.write(serviceKey, "content", new ByteArrayInputStream("safe".getBytes()), 10);
    assertThatThrownBy(
            () -> storage.write(serviceKey, "content", new ByteArrayInputStream("bad".getBytes()), 10))
        .isInstanceOf(MediaStorageUnavailableException.class);
    try (var in = storage.open(serviceKey, "content")) {
      assertThat(new String(in.readAllBytes())).isEqualTo("safe");
    }
    var files = uploads().getParent().getParent().resolve("files");
    Path serviceTarget = files.resolve("target");
    Files.writeString(serviceTarget, "private");
    String linked = UUID.randomUUID().toString();
    Files.createSymbolicLink(files.resolve(linked + ".media"), serviceTarget);
    assertThatThrownBy(() -> storage.open(linked, "content"))
        .isInstanceOf(MediaStorageUnavailableException.class);
    assertThatThrownBy(() -> storage.open("../escape", "content"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  @DisplayName("#33-S16 [장애] 서비스본 쓰기 권한이 없으면 원본과 기존 서비스본을 보존한다")
  void deniedServiceWritePreservesFiles() throws Exception {
    String uploadKey = UUID.randomUUID().toString();
    String existingKey = UUID.randomUUID().toString();
    String outputKey = UUID.randomUUID().toString();
    byte[] input = {1, 2, 3};
    byte[] existing = {4, 5, 6};
    storage.store(uploadKey, new ByteArrayInputStream(input), 10);
    storage.write(existingKey, "content", new ByteArrayInputStream(existing), 10);

    Path files = root.resolve("files");
    var permissions = Files.getPosixFilePermissions(files);
    Path output = files.resolve(outputKey + ".media");
    try {
      Files.setPosixFilePermissions(files, PosixFilePermissions.fromString("r-x------"));
      assumeFalse(Files.isWritable(files), "테스트 프로세스가 POSIX 쓰기 제한을 우회합니다.");
      try (var source = storage.open(uploadKey, "upload")) {
        assertThatThrownBy(() -> storage.write(outputKey, "content", source, 10))
            .isInstanceOf(MediaStorageUnavailableException.class)
            .hasCauseInstanceOf(AccessDeniedException.class);
      }
      assertThat(output).doesNotExist();
      assertThat(uploads().resolve(uploadKey + ".upload")).hasBinaryContent(input);
      assertThat(files.resolve(existingKey + ".media")).hasBinaryContent(existing);
    } finally {
      Files.setPosixFilePermissions(files, permissions);
    }

    try (var source = storage.open(uploadKey, "upload")) {
      storage.write(outputKey, "content", source, 10);
    }
    assertThat(output).hasBinaryContent(input);
  }

  @Test
  @DisplayName("#33-S13 [동시성] 수신 중 파일 삭제는 재시도 대상으로 남기고 철회 후 원본을 정리한다")
  void activeReceiverProtectsOriginalUntilCancelled() throws Exception {
    String key = UUID.randomUUID().toString();
    var entered = new java.util.concurrent.CountDownLatch(1);
    var release = new java.util.concurrent.CountDownLatch(1);
    var pool = java.util.concurrent.Executors.newSingleThreadExecutor();
    var delayed =
        new ByteArrayInputStream(new byte[] {1, 2, 3}) {
          @Override
          public synchronized int read(byte[] b, int off, int len) {
            entered.countDown();
            try {
              release.await(5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException e) {
              Thread.currentThread().interrupt();
              throw new RuntimeException(e);
            }
            return super.read(b, off, len);
          }
        };
    try {
      var writing = pool.submit(() -> storage.store(key, delayed, 100));
      assertThat(entered.await(3, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
      assertThatThrownBy(() -> storage.delete(key))
          .isInstanceOf(MediaStorageUnavailableException.class);
      assertThat(uploads().resolve(key + ".upload")).exists();
      storage.cancel(key);
      release.countDown();
      assertThatThrownBy(() -> writing.get(3, java.util.concurrent.TimeUnit.SECONDS))
          .hasCauseInstanceOf(
              com.pawmento.media.domain.exception.MediaStateConflictException.class);
      storage.delete(key);
      assertThat(uploads().resolve(key + ".upload")).doesNotExist();
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }
}
