package com.pawmento.media.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.domain.*;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false"
    })
@Import(TestcontainersConfiguration.class)
@Transactional
class MediaLocationConsentPersistenceTest {
  @Autowired MediaPersistenceAdapter adapter;
  @Autowired EntityManager em;
  @Autowired JdbcTemplate jdbc;
  private final Instant now = Instant.parse("2026-11-29T00:00:00Z");

  private MediaAsset create() {
    return adapter.save(
        MediaAsset.create(
            9001L,
            9002L,
            "DIARY_ATTACHMENT",
            "a.png",
            "image/png",
            3,
            UUID.randomUUID().toString(),
            now));
  }

  private MediaAsset reload(long id) {
    em.clear();
    return adapter.findById(id).orElseThrow();
  }

  @Test
  @DisplayName("#33-S13 동의 기록은 JPA 저장·재조회에도 보존되고 다른 사진에 승계되지 않는다")
  void persistsConsentWithoutSharingAcrossAssets() {
    var first = create();
    var second = create();
    // 수집 API를 열지 않고 향후 GPS 처리에서 저장할 동의 스냅샷의 왕복을 검증한다.
    jdbc.update(
        "update media_assets set location_consent_granted=true, location_consent_policy_version=?,"
            + " location_consent_granted_at=created_at, location_consent_revision=1 where id=?",
        MediaLocationConsent.POLICY_VERSION,
        first.getId());
    var granted = reload(first.getId());
    assertThat(granted.getLocationConsent())
        .isEqualTo(MediaLocationConsent.grant(MediaLocationConsent.POLICY_VERSION, now));
    granted.begin(now.plusSeconds(1));
    adapter.save(granted);
    assertThat(reload(first.getId()).getLocationConsent()).isEqualTo(granted.getLocationConsent());
    jdbc.update(
        "update media_assets set location_consent_granted=false,"
            + " location_consent_revoked_at=updated_at, location_consent_revision=2 where id=?",
        first.getId());
    var revoked = reload(first.getId());
    revoked.rejectUpload(now.plusSeconds(2));
    adapter.save(revoked);
    assertThat(reload(first.getId()).getLocationConsent())
        .isEqualTo(granted.getLocationConsent().revoke(now.plusSeconds(1)));
    assertThat(reload(second.getId()).getLocationConsent()).isEqualTo(MediaLocationConsent.none());
    var deleting = reload(first.getId());
    deleting.requestDeletion(now.plusSeconds(3));
    deleting.deleted(now.plusSeconds(4));
    adapter.save(deleting);
    assertThat(reload(first.getId()).getLocationConsent()).isEqualTo(MediaLocationConsent.none());
  }

  @Test
  @DisplayName("#44-S13 기존 자산은 동의 컬럼 이관·반복 적용 뒤에도 미동의이며 자산 정보는 유지된다")
  void legacyMigrationDoesNotGrantConsent() throws Exception {
    var original = create();
    em.clear();
    jdbc.execute(
        "alter table media_assets drop constraint ck_media_assets_location_consent,"
            + " drop column location_consent_granted, drop column location_consent_policy_version,"
            + " drop column location_consent_granted_at, drop column location_consent_revoked_at,"
            + " drop column location_consent_revision");
    String sql =
        new ClassPathResource("db/media-location-consent-schema.sql")
            .getContentAsString(StandardCharsets.UTF_8);
    jdbc.execute(sql);
    jdbc.execute(sql);
    var loaded = reload(original.getId());
    assertThat(loaded.getLocationConsent()).isEqualTo(MediaLocationConsent.none());
    assertThat(loaded.getTemporaryStorageKey()).isEqualTo(original.getTemporaryStorageKey());
    assertThat(loaded.getStatus()).isEqualTo(original.getStatus());
    assertThat(loaded.getVersion()).isEqualTo(original.getVersion());
    assertThat(loaded.getUploaderMemberId()).isEqualTo(original.getUploaderMemberId());
  }

  @Test
  @DisplayName("#33-S13 DB도 정책·시각이 빠진 true 동의 스냅샷을 거부한다")
  void databaseRejectsIncompleteConsent() {
    var original = create();
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update media_assets set location_consent_granted=true,"
                        + " location_consent_revision=1 where id=?",
                    original.getId()))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
  }
}
