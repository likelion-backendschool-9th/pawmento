package com.pawmento.media.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.domain.*;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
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
  @Autowired DataSource dataSource;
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
        "alter table media_assets drop constraint ck_media_assets_location_consent_v2,"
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
  @DisplayName("#33-S13 DB도 불완전한 동의와 Java isBlank의 모든 공백 정책 버전을 거부한다")
  void databaseRejectsIncompleteAndBlankConsent() throws Exception {
    var original = create();
    // 이전 trim 제약이 있는 DB도 새 제약으로 교체되는지 같은 시나리오에서 확인한다.
    jdbc.execute(
        "alter table media_assets drop constraint ck_media_assets_location_consent_v2, add"
            + " constraint ck_media_assets_location_consent check (location_consent_revision>=0)");
    jdbc.execute(schemaSql());
    var blanks = new java.util.ArrayList<String>();
    blanks.add("");
    IntStream.rangeClosed(0, Character.MAX_CODE_POINT)
        .filter(Character::isWhitespace)
        .mapToObj(code -> new String(Character.toChars(code)))
        .forEach(blanks::add);
    blanks.add(String.join("", blanks));
    jdbc.execute(
        (ConnectionCallback<Void>)
            connection -> {
              for (String policy : blanks) {
                assertThat(policy.isBlank()).isTrue();
                var savepoint = connection.setSavepoint();
                try (var update =
                    connection.prepareStatement(
                        "update media_assets set location_consent_granted=true,"
                            + " location_consent_revision=1, location_consent_policy_version=?,"
                            + " location_consent_granted_at=created_at where id=?")) {
                  update.setString(1, policy);
                  update.setLong(2, original.getId());
                  assertThatThrownBy(update::executeUpdate)
                      .isInstanceOf(SQLException.class)
                      .satisfies(
                          error ->
                              assertThat(((SQLException) error).getSQLState()).isEqualTo("23514"));
                } finally {
                  connection.rollback(savepoint);
                  connection.releaseSavepoint(savepoint);
                }
              }
              return null;
            });
    for (String policy : List.of("\tvalid-version\n", "\u00a0", "\u2007", "\u202f")) {
      assertThat(policy.isBlank()).isFalse();
      jdbc.update(
          "update media_assets set location_consent_granted=true, location_consent_revision=1,"
              + " location_consent_policy_version=?, location_consent_granted_at=created_at where"
              + " id=?",
          policy,
          original.getId());
      assertThat(reload(original.getId()).getLocationConsent().policyVersion()).isEqualTo(policy);
    }
    assertThatThrownBy(
            () ->
                jdbc.update(
                    "update media_assets set location_consent_policy_version=null where id=?",
                    original.getId()))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
  }

  @Test
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  @DisplayName("#44-S13 이관된 DB에서는 조회 트랜잭션이 열려 있어도 반복 기동이 DDL 잠금을 기다리지 않는다")
  void migratedSchemaDoesNotRunDdlWhileReaderIsOpen() throws Exception {
    String schema = "consent_" + UUID.randomUUID().toString().replace("-", "");
    try (var writer = dataSource.getConnection();
        var reader = dataSource.getConnection();
        var write = writer.createStatement();
        var read = reader.createStatement()) {
      write.execute("create schema " + schema);
      try {
        write.execute(
            "create table " + schema + ".media_assets (like public.media_assets including all)");
        write.execute("set search_path to " + schema);
        write.execute(schemaSql());
        reader.setAutoCommit(false);
        read.execute("set local search_path to " + schema);
        try (var rows = read.executeQuery("select count(*) from media_assets")) {
          assertThat(rows.next()).isTrue();
        }
        // AccessShareLock을 유지한 별도 연결이 있어도 DDL을 건너뛰면 정상 완료된다.
        write.execute("set lock_timeout='250ms'");
        write.execute("set statement_timeout='2s'");
        write.execute(schemaSql());
        write.execute(schemaSql());
      } finally {
        reader.rollback();
        reader.setAutoCommit(true);
        write.execute("reset lock_timeout");
        write.execute("reset statement_timeout");
        write.execute("reset search_path");
        write.execute("drop schema " + schema + " cascade");
      }
    }
  }

  private String schemaSql() throws Exception {
    return new ClassPathResource("db/media-location-consent-schema.sql")
        .getContentAsString(StandardCharsets.UTF_8);
  }
}
