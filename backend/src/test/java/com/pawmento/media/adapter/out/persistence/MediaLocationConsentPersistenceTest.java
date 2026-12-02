package com.pawmento.media.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.domain.*;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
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
  @DisplayName("#44-S13 [이관] 기존 자산은 동의 컬럼 이관·반복 적용 뒤에도 미동의이며 자산 정보는 유지된다")
  void legacyMigrationDoesNotGrantConsent() throws Exception {
    var original = create();
    em.clear();
    jdbc.execute(
        "alter table media_assets drop constraint ck_media_assets_location_consent_v2,"
            + " drop column location_consent_granted, drop column location_consent_policy_version,"
            + " drop column location_consent_granted_at, drop column location_consent_revoked_at,"
            + " drop column location_consent_revision");
    String sql = schemaSql();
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
  @Transactional(propagation = Propagation.NOT_SUPPORTED)
  @DisplayName("#44-S13 [이관] 이관된 DB에서는 조회 트랜잭션이 열려 있어도 반복 기동이 DDL 잠금을 기다리지 않는다")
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
