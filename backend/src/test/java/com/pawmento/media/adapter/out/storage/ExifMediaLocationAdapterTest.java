package com.pawmento.media.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.domain.*;
import com.pawmento.media.support.ExifFixtures;
import java.io.*;
import java.nio.*;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

class ExifMediaLocationAdapterTest {
  private final ExifMediaLocationAdapter adapter = new ExifMediaLocationAdapter();
  private final MediaLocationConsent consent =
      MediaLocationConsent.grant(MediaLocationConsent.POLICY_VERSION, Instant.now());

  @Test
  @DisplayName("#33-S13 세 형식·양쪽 바이트 순서의 GPS는 0도·남위·서경·경계 좌표를 해석한다")
  void formatsAndCoordinateBoundaries() throws Exception {
    for (String mime : List.of("image/jpeg", "image/png", "image/webp"))
      for (ByteOrder order : List.of(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN))
        for (double[] pair :
            List.of(
                new double[] {0, 0}, new double[] {-37.5665, -126.978}, new double[] {90, 180})) {
          var result = extract(mime, ExifFixtures.tiff(pair[0], pair[1], order)).orElseThrow();
          assertThat(result.latitude()).isCloseTo(pair[0], within(0.00000001));
          assertThat(result.longitude()).isCloseTo(pair[1], within(0.00000001));
          assertThat(result.consentRevision()).isEqualTo(1);
          assertThat(result.toString()).isEqualTo("MediaLocationCandidate[REDACTED]");
        }
  }

  @Test
  @DisplayName("#33-S13 잘못된 GPS·분모·참조·누락·순환/범위 밖 포인터는 좌표를 추측하지 않는다")
  void invalidMetadataHasNoCandidate() throws Exception {
    var invalid = new ArrayList<byte[]>();
    var zeroDenominator = tiff();
    ByteBuffer.wrap(zeroDenominator).order(ByteOrder.LITTLE_ENDIAN).putInt(84, 0);
    invalid.add(zeroDenominator);
    var incomplete = tiff();
    ByteBuffer.wrap(incomplete).order(ByteOrder.LITTLE_ENDIAN).putShort(26, (short) 3);
    invalid.add(incomplete);
    var wrongRef = tiff();
    wrongRef[36] = 'X';
    invalid.add(wrongRef);
    var badPointer = tiff();
    ByteBuffer.wrap(badPointer).order(ByteOrder.LITTLE_ENDIAN).putInt(18, Integer.MAX_VALUE);
    invalid.add(badPointer);
    var cycle = tiff();
    ByteBuffer.wrap(cycle).order(ByteOrder.LITTLE_ENDIAN).putInt(22, 8);
    invalid.add(cycle);
    for (int next : new int[] {26, Integer.MAX_VALUE}) {
      var invalidGpsNext = tiff();
      ByteBuffer.wrap(invalidGpsNext).order(ByteOrder.LITTLE_ENDIAN).putInt(76, next);
      invalid.add(invalidGpsNext);
    }
    var hugeCount = tiff();
    ByteBuffer.wrap(hugeCount).order(ByteOrder.LITTLE_ENDIAN).putShort(8, (short) 65535);
    invalid.add(hugeCount);
    var badMinutes = tiff();
    ByteBuffer.wrap(badMinutes).order(ByteOrder.LITTLE_ENDIAN).putInt(88, 60);
    invalid.add(badMinutes);
    invalid.add(ExifFixtures.tiff(91, 181, ByteOrder.LITTLE_ENDIAN));
    invalid.add(new byte[4]);
    Assertions.assertTimeoutPreemptively(
        Duration.ofSeconds(2),
        () -> {
          for (byte[] payload : invalid)
            for (String mime : List.of("image/jpeg", "image/png", "image/webp"))
              assertThat(extract(mime, payload)).isEmpty();
        });
  }

  @Test
  @DisplayName("#33-S13 미동의 GPS 포인터는 좌표를 읽기 전에 거부하고 GPS 없는 정상 EXIF는 허용한다")
  void noConsentNeverReadsCoordinates() throws Exception {
    byte[] brokenGps = tiff();
    ByteBuffer.wrap(brokenGps).order(ByteOrder.LITTLE_ENDIAN).putInt(18, Integer.MAX_VALUE);
    for (String mime : List.of("image/jpeg", "image/png", "image/webp")) {
      assertThatThrownBy(
              () ->
                  adapter.extract(
                      new ByteArrayInputStream(ExifFixtures.image(mime, brokenGps)),
                      mime,
                      MediaLocationConsent.none()))
          .isInstanceOf(MediaValidationFailedException.class)
          .satisfies(
              e ->
                  assertThat(((MediaValidationFailedException) e).reason())
                      .isEqualTo("LOCATION_METADATA_NOT_ALLOWED"));
      assertThatThrownBy(
              () ->
                  adapter.extract(
                      new ByteArrayInputStream(ExifFixtures.image(mime, new byte[4])),
                      mime,
                      MediaLocationConsent.none()))
          .isInstanceOf(MediaValidationFailedException.class)
          .satisfies(
              e ->
                  assertThat(((MediaValidationFailedException) e).reason())
                      .isEqualTo("INVALID_LOCATION_METADATA"));
      byte[] noGps = tiff();
      ByteBuffer.wrap(noGps).order(ByteOrder.LITTLE_ENDIAN).putShort(10, (short) 0x0112);
      assertThat(
              adapter.extract(
                  new ByteArrayInputStream(ExifFixtures.image(mime, noGps)),
                  mime,
                  MediaLocationConsent.none()))
          .isEmpty();
    }
  }

  @Test
  @DisplayName("#33-S13 파일·EXIF 예산 초과는 제한된 입력에서 거부하고 저장소 읽기 장애는 재시도 대상으로 보존한다")
  void boundedInputAndReadFailure() throws Exception {
    assertThatThrownBy(
            () ->
                adapter.extract(
                    new ByteArrayInputStream(new byte[(int) MediaAsset.MAX_FILE_BYTES + 2]),
                    "image/png",
                    consent))
        .isInstanceOf(MediaValidationFailedException.class)
        .satisfies(
            e ->
                assertThat(((MediaValidationFailedException) e).reason())
                    .isEqualTo("FILE_TOO_LARGE"));
    assertThatThrownBy(() -> extract("image/png", new byte[1024 * 1024 + 1]))
        .isInstanceOf(MediaValidationFailedException.class);
    byte[] image = ExifFixtures.image("image/jpeg", tiff());
    int appLength = tiff().length + 10;
    var duplicate = new ByteArrayOutputStream();
    duplicate.write(image, 0, 2);
    for (int i = 0; i < 2; i++) duplicate.write(image, 2, appLength);
    duplicate.write(image, 2 + appLength, image.length - 2 - appLength);
    assertThat(
            adapter.extract(
                new ByteArrayInputStream(duplicate.toByteArray()), "image/jpeg", consent))
        .isEmpty();
    var tooMany = new ByteArrayOutputStream();
    tooMany.write(image, 0, 2);
    for (int i = 0; i < 17; i++) tooMany.write(image, 2, appLength);
    tooMany.write(image, 2 + appLength, image.length - 2 - appLength);
    assertThatThrownBy(
            () ->
                adapter.extract(
                    new ByteArrayInputStream(tooMany.toByteArray()), "image/jpeg", consent))
        .isInstanceOf(MediaValidationFailedException.class);
    byte[] trailing = java.util.Arrays.copyOf(image, image.length + 2);
    assertThatThrownBy(
            () -> adapter.extract(new ByteArrayInputStream(trailing), "image/jpeg", consent))
        .isInstanceOf(MediaValidationFailedException.class);
    var failure = new IOException("storage failure");
    InputStream broken =
        new InputStream() {
          @Override
          public int read() throws IOException {
            throw failure;
          }
        };
    assertThatThrownBy(() -> adapter.extract(broken, "image/jpeg", consent))
        .isInstanceOf(MediaStorageUnavailableException.class)
        .hasCause(failure);
  }

  private byte[] tiff() {
    return ExifFixtures.tiff(37.5, 127.5, ByteOrder.LITTLE_ENDIAN);
  }

  private Optional<MediaLocationCandidate> extract(String mime, byte[] payload) throws Exception {
    return adapter.extract(
        new ByteArrayInputStream(ExifFixtures.image(mime, payload)), mime, consent);
  }
}
