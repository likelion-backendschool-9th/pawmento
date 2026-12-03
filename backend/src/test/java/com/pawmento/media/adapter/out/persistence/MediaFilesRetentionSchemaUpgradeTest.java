package com.pawmento.media.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.domain.MediaUploadStatus;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false",
      "pawmento.postcard.worker.enabled=false"
    })
class MediaFilesRetentionSchemaUpgradeTest {
  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;
  @Autowired PlatformTransactionManager transactionManager;

  @Test
  @DisplayName("#498-S10 [이관] 보존 시각 열이 없는 DB에서 기동해 기존 상태 CHECK 안에서 보존을 저장한다")
  void addsNullableRetentionTimeWithoutReplacingStatusCheck() throws Exception {
    String schema = "media498_" + UUID.randomUUID().toString().replace("-", "");
    String table = schema + ".media_assets";
    jdbc.execute("create schema " + schema);
    try {
      jdbc.execute("create table " + table + " (like public.media_assets including all)");
      jdbc.execute("alter table " + table + " drop column files_retained_at");
      Long assetId = insertLegacyAsset(table);
      var before = statusChecks(table);
      assertThat(before).isNotEmpty();

      String mediaSchema = new ClassPathResource("db/media-schema.sql")
          .getContentAsString(StandardCharsets.UTF_8);
      var registry = new StandardServiceRegistryBuilder()
          .applySetting(AvailableSettings.JAKARTA_NON_JTA_DATASOURCE, dataSource)
          .applySetting(AvailableSettings.DEFAULT_SCHEMA, schema)
          .applySetting(AvailableSettings.PHYSICAL_NAMING_STRATEGY,
              CamelCaseToUnderscoresNamingStrategy.class.getName())
          .applySetting(AvailableSettings.HBM2DDL_AUTO, "update")
          .build();
      try (var factory = new MetadataSources(registry)
          .addAnnotatedClass(MediaAssetJpaEntity.class).buildMetadata().buildSessionFactory()) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
          jdbc.execute("set local search_path to " + schema);
          jdbc.execute(mediaSchema);
        });
        assertThat(jdbc.queryForObject("""
            select is_nullable from information_schema.columns
            where table_schema = ? and table_name = 'media_assets' and column_name = 'files_retained_at'
            """, String.class, schema)).isEqualTo("YES");

        Instant retainedAt = Instant.parse("2026-11-29T00:01:00Z");
        factory.inTransaction(session -> {
          var asset = session.find(MediaAssetJpaEntity.class, assetId).toDomain();
          assertThat(asset.getStatus()).isEqualTo(MediaUploadStatus.DELETING);
          assertThat(asset.getFilesRetainedAt()).isNull();
          asset.deletedKeepingFiles(retainedAt);
          session.merge(MediaAssetJpaEntity.from(asset));
        });
        factory.inSession(session -> {
          var asset = session.find(MediaAssetJpaEntity.class, assetId).toDomain();
          assertThat(asset.getStatus()).isEqualTo(MediaUploadStatus.DELETED);
          assertThat(asset.getFilesRetainedAt()).isEqualTo(retainedAt);
        });
        assertThat(statusChecks(table)).isEqualTo(before);
      } finally {
        StandardServiceRegistryBuilder.destroy(registry);
      }
    } finally {
      jdbc.execute("drop schema " + schema + " cascade");
    }
  }

  private Long insertLegacyAsset(String table) {
    return jdbc.queryForObject("""
        insert into %s (uploader_member_id, purpose, media_type, original_filename, declared_mime_type,
          declared_size_bytes, temporary_storage_key, status, created_at, expires_at, updated_at,
          temporary_file_deleted, version)
        values (1, 'COMMUNITY_POST_ATTACHMENT', 'IMAGE', 'a.png', 'image/png', 3, ?, 'DELETING',
          timestamptz '2026-11-29 00:00:00+00', timestamptz '2026-11-29 00:10:00+00',
          timestamptz '2026-11-29 00:00:00+00', false, 0)
        returning id
        """.formatted(table), Long.class, UUID.randomUUID().toString());
  }

  private List<Map<String, Object>> statusChecks(String table) {
    return jdbc.queryForList("""
        select oid, pg_get_constraintdef(oid) from pg_constraint
        where conrelid = ?::regclass and contype = 'c' and pg_get_constraintdef(oid) like '%status%'
        order by oid
        """, table);
  }
}
