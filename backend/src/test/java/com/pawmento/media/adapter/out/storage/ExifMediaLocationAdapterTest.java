package com.pawmento.media.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.application.exception.MediaValidationFailedException;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.MediaLocationCandidate;
import com.pawmento.media.domain.MediaLocationConsent;
import com.pawmento.media.support.ExifFixtures;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteOrder;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExifMediaLocationAdapterTest {
  private final ExifMediaLocationAdapter adapter = new ExifMediaLocationAdapter();
  private final MediaLocationConsent consent =
      MediaLocationConsent.grant(MediaLocationConsent.POLICY_VERSION, Instant.now());

  @Test
  @DisplayName("#33-S13 [경계] 파일·EXIF 크기와 JPEG APP 세그먼트 한도를 검사한다")
  void boundedInputAndReadFailure() throws Exception {
    assertThatThrownBy(
            () ->
                adapter.extract(
                    new ByteArrayInputStream(new byte[(int) MediaAsset.MAX_FILE_BYTES + 1]),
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
  }

  private byte[] tiff() {
    return ExifFixtures.tiff(37.5, 127.5, ByteOrder.LITTLE_ENDIAN);
  }

  private Optional<MediaLocationCandidate> extract(String mime, byte[] payload) throws Exception {
    return adapter.extract(
        new ByteArrayInputStream(ExifFixtures.image(mime, payload)), mime, consent);
  }
}
