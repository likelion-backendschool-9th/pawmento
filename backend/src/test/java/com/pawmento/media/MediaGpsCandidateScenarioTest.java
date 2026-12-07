package com.pawmento.media;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.adapter.out.persistence.MediaValidationJobJpaRepository;
import com.pawmento.media.application.exception.MediaPersistenceUnavailableException;
import com.pawmento.media.application.exception.MediaValidationFailedException;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.application.service.MediaWorkTransactions;
import com.pawmento.media.domain.*;
import com.pawmento.media.support.ExifFixtures;
import com.pawmento.support.PawmentoSpringTest;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.json.JsonMapper;

@PawmentoSpringTest
@TestPropertySource(properties = "spring.datasource.hikari.connection-init-sql=SET lock_timeout='250ms'")
@org.junit.jupiter.api.extension.ExtendWith(
    org.springframework.boot.test.system.OutputCaptureExtension.class)
class MediaGpsCandidateScenarioTest {
  @Autowired SaveMediaAssetPort save;
  @Autowired LoadMediaAssetPort load;
  @Autowired StoreMediaUploadPort upload;
  @Autowired ReadMediaFilePort files;
  @Autowired EnqueueMediaValidationPort enqueue;
  @Autowired ProcessMediaWorkUseCase worker;
  @Autowired MediaWorkTransactions transactions;
  @Autowired MediaValidationJobJpaRepository jobs;
  @Autowired MediaWorkQueuePort queue;
  @Autowired ValidateMediaFilePort validator;
  @Autowired ExtractMediaLocationPort extractor;
  @Autowired JdbcTemplate jdbc;
  @Autowired JsonMapper json;
  @Autowired javax.sql.DataSource dataSource;
  @Autowired org.springframework.transaction.PlatformTransactionManager transactionManager;
  @Autowired StoreMediaLocationPort locations;

  @BeforeEach
  void isolateJobs() {
    jobs.deleteAll();
  }

  /** 공개 동의 API는 계속 409다. 기존 세션과 같은 상태를 구성하고 동의만 테스트 DB에 주입한다. */
  private MediaAsset processing(String mime, byte[] data, boolean consent) {
    Instant now = Instant.now();
    var a =
        MediaAsset.create(
            9001L,
            9002L,
            "DIARY_ATTACHMENT",
            "photo",
            mime,
            data.length,
            UUID.randomUUID().toString(),
            now);
    a = save.save(a);
    a.begin(now);
    a.received(
        upload.store(
            a.getTemporaryStorageKey(), new ByteArrayInputStream(data), MediaAsset.MAX_FILE_BYTES),
        now);
    a = save.save(a);
    if (consent)
      jdbc.update(
          "update media_assets set location_consent_granted=true,"
              + " location_consent_policy_version=?,location_consent_granted_at=created_at,"
              + " location_consent_revision=1 where id=?",
          MediaLocationConsent.POLICY_VERSION,
          a.getId());
    enqueue.enqueue(a.getId(), now);
    return load.findById(a.getId()).orElseThrow();
  }

  private byte[] photo(String mime) throws Exception {
    return ExifFixtures.image(mime, ExifFixtures.tiff(-37.5, -127.5, ByteOrder.LITTLE_ENDIAN));
  }

  private long candidateCount(long id) {
    return jdbc.queryForObject(
        "select count(*) from media_asset_location where asset_id=?", Long.class, id);
  }

  @Test
  @DisplayName("#33-S13 실제 세 형식의 READY·비공개 후보가 함께 저장되고 서비스본·썸네일·일반 응답은 GPS를 노출하지 않는다")
  void privateCandidatesAndSanitizedFiles() throws Exception {
    assertPrivateCandidatesAndSanitizedFiles();
    assertUnconsentedGpsIsRejected();
    assertMalformedGpsDoesNotRejectValidPixels();
    assertCoordinateBoundaries();
    assertConsentBeforeReadingCoordinates();
  }

  @Test
  @DisplayName("#893-S3/S5 MPF 사진이 READY가 되고 주 JPEG로 서비스본과 GPS 후보를 만든다")
  void mpfUploadUsesPrimaryJpegForContentAndGps() throws Exception {
    byte[] primary = photo("image/jpeg");
    var smallJpeg = new ByteArrayOutputStream();
    ImageIO.write(
        new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB),
        "jpeg",
        smallJpeg);
    byte[] auxiliaryJpeg = smallJpeg.toByteArray();
    var auxiliaryAttributes = ByteBuffer.allocate(38).order(ByteOrder.LITTLE_ENDIAN);
    auxiliaryAttributes.putShort((short) 0x4949).putShort((short) 42).putInt(8);
    auxiliaryAttributes.putShort((short) 2);
    auxiliaryAttributes.putShort((short) 0xb000).putShort((short) 7).putInt(4);
    auxiliaryAttributes.put(new byte[] {'0', '1', '0', '0'});
    auxiliaryAttributes.putShort((short) 0xb101).putShort((short) 4).putInt(1).putInt(2);
    auxiliaryAttributes.putInt(0);
    byte[] auxiliary = withMpf(auxiliaryJpeg, auxiliaryAttributes.array());

    var index = ByteBuffer.allocate(100).order(ByteOrder.LITTLE_ENDIAN);
    index.putShort((short) 0x4949).putShort((short) 42).putInt(8);
    index.putShort((short) 3);
    index.putShort((short) 0xb000).putShort((short) 7).putInt(4);
    index.put(new byte[] {'0', '1', '0', '0'});
    index.putShort((short) 0xb001).putShort((short) 4).putInt(1).putInt(2);
    index.putShort((short) 0xb002).putShort((short) 7).putInt(32).putInt(50);
    index.putInt(82);
    int primarySize = primary.length + index.capacity() + 8;
    index.putInt(0).putInt(primarySize).putInt(0).putInt(0);
    index.putInt(0).putInt(auxiliary.length).putInt(primarySize - 10).putInt(0);
    index.putShort((short) 1);
    index.putShort((short) 0xb101).putShort((short) 4).putInt(1).putInt(1).putInt(0);
    var mpf = new ByteArrayOutputStream();
    mpf.writeBytes(withMpf(primary, index.array()));
    mpf.writeBytes(auxiliary);

    var asset = processing("image/jpeg", mpf.toByteArray(), true);
    assertThat(worker.processNext()).isTrue();
    var ready = load.findById(asset.getId()).orElseThrow();
    assertThat(ready.getStatus()).isEqualTo(MediaUploadStatus.READY);
    var original = ImageIO.read(new ByteArrayInputStream(primary));
    try (var input = files.open(ready.getVerified().storageKey(), "content")) {
      var content = ImageIO.read(input);
      assertThat(content.getWidth()).isEqualTo(original.getWidth());
      assertThat(content.getHeight()).isEqualTo(original.getHeight());
    }
    assertThat(jdbc.queryForMap(
            "select latitude,longitude,source from media_asset_location where asset_id=?", asset.getId()))
        .containsEntry("latitude", -37.5)
        .containsEntry("longitude", -127.5)
        .containsEntry("source", "EXIF");
  }

  private static byte[] withMpf(byte[] jpeg, byte[] tiff) {
    var out = new ByteArrayOutputStream();
    out.write(jpeg, 0, 2);
    out.writeBytes(ByteBuffer.allocate(8).putShort((short) 0xffe2)
        .putShort((short) (tiff.length + 6)).put(new byte[] {'M', 'P', 'F', 0}).array());
    out.writeBytes(tiff);
    out.write(jpeg, 2, jpeg.length - 2);
    return out.toByteArray();
  }

  private void assertPrivateCandidatesAndSanitizedFiles() throws Exception {
    for (String mime : List.of("image/jpeg", "image/png", "image/webp")) {
      var a = processing(mime, photo(mime), true);
      assertThat(worker.processNext()).isTrue();
      var ready = load.findById(a.getId()).orElseThrow();
      assertThat(ready.getStatus()).as("%s", mime).isEqualTo(MediaUploadStatus.READY);
      var point =
          jdbc.queryForMap(
              "select latitude,longitude,source,consent_revision from media_asset_location where"
                  + " asset_id=?",
              a.getId());
      assertThat(point)
          .containsEntry("latitude", -37.5)
          .containsEntry("longitude", -127.5)
          .containsEntry("source", "EXIF")
          .containsEntry("consent_revision", 1L);
      try (var input = files.open(ready.getVerified().storageKey(), "content")) {
        assertThat(
                extractor.extract(
                    input, ready.getVerified().mimeType(), MediaLocationConsent.none()))
            .isEmpty();
      }
      try (var input = files.open(ready.getVerified().storageKey(), "thumbnail")) {
        assertThat(extractor.extract(input, "image/jpeg", MediaLocationConsent.none())).isEmpty();
      }
      assertThat(json.writeValueAsString(GetMediaUploadResult.from(ready)))
          .doesNotContain("latitude", "longitude", "consentRevision", "-37.5", "-127.5");
      new org.springframework.transaction.support.TransactionTemplate(transactionManager)
          .executeWithoutResult(
              status -> {
                ready.requestDeletion(Instant.now());
                save.save(ready);
                queue.enqueueDeletion(ready.getId(), Instant.now());
              });
      assertThat(worker.processNext()).isTrue();
      assertThat(load.findById(ready.getId()).orElseThrow().getStatus())
          .isEqualTo(MediaUploadStatus.DELETED);
      assertThat(candidateCount(ready.getId())).isZero();
    }
  }

  private void assertUnconsentedGpsIsRejected() throws Exception {
    for (String mime : List.of("image/jpeg", "image/png", "image/webp")) {
      var a = processing(mime, photo(mime), false);
      assertThat(worker.processNext()).isTrue();
      var rejected = load.findById(a.getId()).orElseThrow();
      assertThat(rejected.getStatus()).as("%s", mime).isEqualTo(MediaUploadStatus.REJECTED);
      assertThat(rejected.getFailureReason()).isEqualTo("LOCATION_METADATA_NOT_ALLOWED");
      assertThat(rejected.getVerified()).isNull();
      assertThat(candidateCount(a.getId())).isZero();
    }
  }

  private void assertMalformedGpsDoesNotRejectValidPixels() throws Exception {
    for (String mime : List.of("image/jpeg", "image/png", "image/webp")) {
      byte[] zeroDenominator = tiff();
      ByteBuffer.wrap(zeroDenominator).order(ByteOrder.LITTLE_ENDIAN).putInt(84, 0);
      assertReadyWithoutCandidate(mime, "분모 0", zeroDenominator);
      for (int next : new int[] {26, Integer.MAX_VALUE}) {
        byte[] payload = tiff();
        ByteBuffer.wrap(payload).order(ByteOrder.LITTLE_ENDIAN).putInt(76, next);
        assertReadyWithoutCandidate(mime, "GPS next=" + next, payload);
      }
    }
  }

  private void assertReadyWithoutCandidate(String mime, String fault, byte[] payload)
      throws Exception {
    byte[] photo = ExifFixtures.image(mime, payload);
    var a = processing(mime, photo, true);
    assertThat(extractor.extract(new ByteArrayInputStream(photo), mime, a.getLocationConsent()))
        .as("%s %s", mime, fault)
        .isEmpty();
    assertThat(worker.processNext()).as("%s %s", mime, fault).isTrue();
    assertThat(load.findById(a.getId()).orElseThrow().getStatus())
        .as("%s %s", mime, fault)
        .isEqualTo(MediaUploadStatus.READY);
    assertThat(candidateCount(a.getId())).as("%s %s", mime, fault).isZero();
  }

  private byte[] tiff() {
    return ExifFixtures.tiff(37.5, 127.5, ByteOrder.LITTLE_ENDIAN);
  }

  private void assertCoordinateBoundaries() throws Exception {
    var consent = MediaLocationConsent.grant(MediaLocationConsent.POLICY_VERSION, Instant.now());
    for (String mime : List.of("image/jpeg", "image/png", "image/webp")) {
      for (ByteOrder order : List.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN))
        for (double[] pair :
            List.of(
                new double[] {0, 0}, new double[] {-37.5665, -126.978}, new double[] {90, 180})) {
          var photo = ExifFixtures.image(mime, ExifFixtures.tiff(pair[0], pair[1], order));
          var candidate = extractor.extract(new ByteArrayInputStream(photo), mime, consent);
          assertThat(candidate).as("%s %s (%s, %s)", mime, order, pair[0], pair[1]).isPresent();
          var result = candidate.orElseThrow();
          String input = "%s %s (%s, %s)".formatted(mime, order, pair[0], pair[1]);
          assertThat(result.latitude()).as(input).isCloseTo(pair[0], within(0.00000001));
          assertThat(result.longitude()).as(input).isCloseTo(pair[1], within(0.00000001));
          assertThat(result.consentRevision()).isEqualTo(1);
          assertThat(result.toString()).isEqualTo("MediaLocationCandidate[REDACTED]");
        }
      byte[] incomplete = tiff();
      ByteBuffer.wrap(incomplete).order(ByteOrder.LITTLE_ENDIAN).putShort(26, (short) 3);
      var photo = ExifFixtures.image(mime, incomplete);
      assertThat(extractor.extract(new ByteArrayInputStream(photo), mime, consent))
          .as("%s GPS 필드 누락", mime)
          .isEmpty();
    }
  }

  private void assertConsentBeforeReadingCoordinates() throws Exception {
    byte[] brokenGps = tiff();
    ByteBuffer.wrap(brokenGps).order(ByteOrder.LITTLE_ENDIAN).putInt(18, Integer.MAX_VALUE);
    for (String mime : List.of("image/jpeg", "image/png", "image/webp")) {
      assertThatThrownBy(
              () ->
                  extractor.extract(
                      new ByteArrayInputStream(ExifFixtures.image(mime, brokenGps)),
                      mime,
                      MediaLocationConsent.none()))
          .as("%s 손상된 GPS 포인터", mime)
          .isInstanceOfSatisfying(
              MediaValidationFailedException.class,
              e -> assertThat(e.reason()).isEqualTo("LOCATION_METADATA_NOT_ALLOWED"));
      assertThatThrownBy(
              () ->
                  extractor.extract(
                      new ByteArrayInputStream(ExifFixtures.image(mime, new byte[4])),
                      mime,
                      MediaLocationConsent.none()))
          .as("%s 짧은 EXIF", mime)
          .isInstanceOfSatisfying(
              MediaValidationFailedException.class,
              e -> assertThat(e.reason()).isEqualTo("INVALID_LOCATION_METADATA"));
      byte[] noGps = tiff();
      ByteBuffer.wrap(noGps).order(ByteOrder.LITTLE_ENDIAN).putShort(10, (short) 0x0112);
      assertThat(
              extractor.extract(
                  new ByteArrayInputStream(ExifFixtures.image(mime, noGps)),
                  mime,
                  MediaLocationConsent.none()))
          .as("%s GPS 없는 EXIF", mime)
          .isEmpty();
    }
  }

  @Test
  @DisplayName("#33-S14 [장애] 후보 DB 저장 실패는 READY도 롤백하고 원본을 보존해 재시도한다")
  void candidateFailureRollsBackReady() throws Exception {
    var a = processing("image/jpeg", photo("image/jpeg"), true);
    doThrow(
            new MediaPersistenceUnavailableException(
                new java.sql.SQLTransientConnectionException("connection unavailable")))
        .when(locations)
        .replace(eq(a.getId()), any());
    try {
      assertThat(worker.processNext()).isTrue();
      assertThat(load.findById(a.getId()).orElseThrow().getStatus())
          .isEqualTo(MediaUploadStatus.PROCESSING);
      assertThat(candidateCount(a.getId())).isZero();
      assertThat(jobs.findById(a.getId()).orElseThrow().getStatus()).isEqualTo("RETRY");
      try (var input = files.open(a.getTemporaryStorageKey(), "upload")) {
        assertThat(input.read()).isNotEqualTo(-1);
      }
    } finally {
      reset(locations);
    }
    jdbc.update(
        "update media_validation_jobs set next_attempt_at=? where asset_id=?",
        Timestamp.from(Instant.now().minusSeconds(1)),
        a.getId());
    assertThat(worker.processNext()).isTrue();
    assertThat(load.findById(a.getId()).orElseThrow().getStatus())
        .isEqualTo(MediaUploadStatus.READY);
    assertThat(candidateCount(a.getId())).isEqualTo(1);
  }

  @Test
  @DisplayName("#33-S14 실제 DB 제약 위반은 롤백·영구 실패로 남고 앱·DB 서버 로그에 좌표가 없다")
  void realConstraintFailureDoesNotLeakOrRetry(
      org.springframework.boot.test.system.CapturedOutput output) throws Exception {
    assertThat(
            jdbc.queryForMap(
                "select current_setting('log_error_verbosity') as verbosity,"
                    + " current_setting('log_parameter_max_length') as parameters,"
                    + " current_setting('log_parameter_max_length_on_error') as error_parameters,"
                    + " current_setting('log_statement') as statements,"
                    + " current_setting('log_min_error_statement') as error_statements,"
                    + " current_setting('log_line_prefix') as prefix"))
        .containsEntry("verbosity", "terse")
        .containsEntry("parameters", "0")
        .containsEntry("error_parameters", "0")
        .containsEntry("statements", "none")
        .containsEntry("error_statements", "panic")
        .containsEntry("prefix", "%m [%p] %e ");
    var a = processing("image/jpeg", photo("image/jpeg"), true);
    // 도메인에서 유효한 좌표를 DB에서만 거부해 실제 JDBC/Hibernate 오류 상세를 발생시킨다.
    jdbc.execute(
        "alter table media_asset_location add constraint ck_test_candidate_failure check (latitude"
            + " < -80) not valid");
    try {
      assertThat(worker.processNext()).isTrue();
      assertThat(load.findById(a.getId()).orElseThrow().getStatus())
          .isEqualTo(MediaUploadStatus.PROCESSING);
      assertThat(candidateCount(a.getId())).isZero();
      assertThat(jobs.findById(a.getId()).orElseThrow().getStatus()).isEqualTo("FAILED");
      assertThat(worker.processNext()).isFalse();
      assertThat(output.getAll())
          .contains("ck_test_candidate_failure", "DataIntegrityViolationException")
          .doesNotContain("-37.5", "-127.5", "Failing row contains");
      org.awaitility.Awaitility.await()
          .atMost(java.time.Duration.ofSeconds(5))
          .untilAsserted(
              () ->
                  assertThat(TestcontainersConfiguration.postgresLogs())
                      .contains("ck_test_candidate_failure", "23514")
                      .doesNotContain("-37.5", "-127.5", "Failing row contains", "parameters:"));
      try (var input = files.open(a.getTemporaryStorageKey(), "upload")) {
        assertThat(input.read()).isNotEqualTo(-1);
      }
    } finally {
      jdbc.execute("alter table media_asset_location drop constraint ck_test_candidate_failure");
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  @DisplayName("#33-S14 [동시성] 후보 DELETE flush와 커밋의 실제 잠금 타임아웃은 RETRY 후 자산·후보 정리를 완료한다")
  void deletionTimeoutRetriesAndFinishes(
      boolean atCommit, org.springframework.boot.test.system.CapturedOutput output)
      throws Exception {
    var a = processing("image/jpeg", photo("image/jpeg"), true);
    assertThat(worker.processNext()).isTrue();
    var ready = load.findById(a.getId()).orElseThrow();
    new org.springframework.transaction.support.TransactionTemplate(transactionManager)
        .executeWithoutResult(
            status -> {
              ready.requestDeletion(Instant.now());
              save.save(ready);
              queue.enqueueDeletion(ready.getId(), Instant.now());
            });
    long lockKey = 7300325000L + a.getId();
    if (atCommit) {
      // DELETE 문 자체가 아니라 트랜잭션 커밋에서만 실행되는 지연 트리거다.
      jdbc.execute(
          "create function test_media_delete_commit_lock() returns trigger language plpgsql as $$"
              + " begin perform pg_advisory_xact_lock("
              + lockKey
              + "); return old; end $$");
      jdbc.execute(
          "create constraint trigger test_media_delete_commit_lock after delete on"
              + " media_asset_location deferrable initially deferred for each row execute function"
              + " test_media_delete_commit_lock()");
    }
    try {
      try (var holder = dataSource.getConnection();
          var statement = holder.createStatement()) {
        holder.setAutoCommit(false);
        try {
          if (atCommit) statement.execute("select pg_advisory_xact_lock(" + lockKey + ")");
          else
            statement.execute(
                "select asset_id from media_asset_location where asset_id="
                    + a.getId()
                    + " for update");
          assertThat(worker.processNext()).isTrue();
          assertThat(load.findById(a.getId()).orElseThrow().getStatus())
              .isEqualTo(MediaUploadStatus.DELETING);
          assertThat(candidateCount(a.getId())).isEqualTo(1);
          var failed = jobs.findById(a.getId()).orElseThrow();
          assertThat(failed.getStatus()).isEqualTo("RETRY");
          if (atCommit)
            assertThat(failed.getLastError()).isNotEqualTo("MediaPersistenceUnavailableException");
          else assertThat(failed.getLastError()).isEqualTo("MediaPersistenceUnavailableException");
          assertThat(output.getAll()).contains("canceling statement due to lock timeout");
        } finally {
          holder.rollback();
        }
      }
    } finally {
      if (atCommit) {
        jdbc.execute("drop trigger test_media_delete_commit_lock on media_asset_location");
        jdbc.execute("drop function test_media_delete_commit_lock()");
      }
    }
    jdbc.update(
        "update media_validation_jobs set next_attempt_at=? where asset_id=?",
        Timestamp.from(Instant.now().minusSeconds(1)),
        a.getId());
    assertThat(worker.processNext()).isTrue();
    assertThat(load.findById(a.getId()).orElseThrow().getStatus())
        .isEqualTo(MediaUploadStatus.DELETED);
    assertThat(candidateCount(a.getId())).isZero();
    assertThat(jobs.findById(a.getId()).orElseThrow().getStatus()).isEqualTo("DONE");
  }

  @Test
  @DisplayName("#33-S14 추출 후 동의 철회·이전 임대 완료가 겹쳐도 후보는 부활하지 않는다")
  void rechecksConsentAndJobOwnershipBeforePublishing() throws Exception {
    var a = processing("image/jpeg", photo("image/jpeg"), true);
    var work = transactions.claim().orElseThrow();
    var result = validator.validate(a, work.token());
    assertThat(result.location()).isPresent();
    jdbc.update(
        "update media_assets set location_consent_granted=false,location_consent_revoked_at=?,"
            + " location_consent_revision=2,updated_at=? where id=?",
        Timestamp.from(Instant.now()),
        Timestamp.from(Instant.now()),
        a.getId());
    assertThat(transactions.success(work, result.media(), result.location())).isTrue();
    assertThat(load.findById(a.getId()).orElseThrow().getStatus())
        .isEqualTo(MediaUploadStatus.READY);
    assertThat(candidateCount(a.getId())).isZero();
    transactions.finished(work);

    var b = processing("image/jpeg", photo("image/jpeg"), true);
    var stale = transactions.claim().orElseThrow();
    jdbc.update(
        "update media_validation_jobs set lease_until=? where asset_id=?",
        Timestamp.from(Instant.now().minusSeconds(1)),
        b.getId());
    var current = transactions.claim().orElseThrow();
    assertThat(current.token()).isNotEqualTo(stale.token());
    var oldResult = validator.validate(b, stale.token());
    assertThat(transactions.success(stale, oldResult.media(), oldResult.location())).isFalse();
    assertThat(candidateCount(b.getId())).isZero();
    assertThat(load.findById(b.getId()).orElseThrow().getStatus())
        .isEqualTo(MediaUploadStatus.PROCESSING);
  }
}
