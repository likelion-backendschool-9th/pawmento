package com.pawmento.postcard.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 이미 엽서 행이 있는 옛 postcards 테이블(generator 열이 생기기 전)에, 앱과 같은 ddl-auto update가 새 열을
// 안전하게 더하는지 확인한다. 실제 테이블을 건드리지 않도록 임시 스키마에서 같은 엔티티로 업데이트한다.
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false",
      "pawmento.postcard.worker.enabled=false"
    })
class PostcardSchemaUpgradeTest {
  @Autowired MockMvc mvc;
  @Autowired CreatePetUseCase pets;
  @Autowired PlatformTransactionManager transactions;
  @Autowired DataSource dataSource;
  @Autowired JdbcTemplate jdbc;

  String schema;

  @BeforeEach
  void createSchema() {
    schema = "legacy_" + UUID.randomUUID().toString().replace("-", "");
    jdbc.execute("create schema " + schema);
    runSchemaUpdate();
  }

  void createLegacyTable() {
    jdbc.execute(
        "alter table %s.postcards drop column generator, drop column image_content_type"
            .formatted(schema));
    insert(1, "DIARY", "공원 산책");
    insert(2, "DIARY", "바닷가");
  }

  @AfterEach
  void dropLegacyTable() {
    jdbc.execute("drop schema if exists " + schema + " cascade");
  }

  void insert(long id, String kind, String content) {
    jdbc.update(
        """
        insert into %s.postcards (id, pet_id, owner_member_id, source_kind, source_id,
          source_content, source_pet_species, title, text, status, requested_on, created_at)
        values (?, 10, 100, ?, 7, ?, 'DOG', '콩이와 함께한 작은 순간', ?, 'PROCESSING',
          date '2026-11-21', now())
        """
            .formatted(schema),
        id,
        kind,
        content,
        content);
  }

  void runSchemaUpdate() {
    var registry =
        new StandardServiceRegistryBuilder()
            .applySetting(AvailableSettings.JAKARTA_NON_JTA_DATASOURCE, dataSource)
            .applySetting(AvailableSettings.DEFAULT_SCHEMA, schema)
            .applySetting(
                AvailableSettings.PHYSICAL_NAMING_STRATEGY,
                CamelCaseToUnderscoresNamingStrategy.class.getName())
            // 앱 설정(spring.jpa.hibernate.ddl-auto: update)과 같은 방식이다.
            .applySetting(AvailableSettings.HBM2DDL_AUTO, "update")
            .build();
    try {
      new MetadataSources(registry)
          .addAnnotatedClass(PostcardJpaEntity.class)
          .buildMetadata()
          .buildSessionFactory()
          .close();
    } finally {
      StandardServiceRegistryBuilder.destroy(registry);
    }
  }

  List<Map<String, Object>> newColumns() {
    return jdbc.queryForList(
        """
        select column_name, is_nullable from information_schema.columns
        where table_schema = ? and table_name = 'postcards'
          and column_name in ('generator', 'image_content_type')
        order by column_name
        """,
        schema);
  }

  Map<Long, String> generators() {
    var result = new java.util.HashMap<Long, String>();
    jdbc.queryForList("select id, generator from %s.postcards".formatted(schema))
        .forEach(r -> result.put(((Number) r.get("id")).longValue(), (String) r.get("generator")));
    return result;
  }

  @Test
  @DisplayName("#103-S4 엽서 행이 있는 옛 테이블에도 생성기 열이 추가되고, 기존 행은 가짜 생성기로 채워진다")
  void existingRowsGetFakeGenerator() {
    createLegacyTable();
    assertThat(newColumns()).isEmpty();

    runSchemaUpdate();

    assertThat(newColumns())
        .containsExactly(
            Map.of("column_name", "generator", "is_nullable", "NO"),
            Map.of("column_name", "image_content_type", "is_nullable", "YES"));
    assertThat(generators()).containsOnly(Map.entry(1L, "fake"), Map.entry(2L, "fake"));
    assertThat(
            jdbc.queryForList(
                "select source_content from %s.postcards order by id".formatted(schema),
                String.class))
        .containsExactly("공원 산책", "바닷가");
  }

  @Test
  @DisplayName("#103-S4 스키마 업데이트를 다시 실행해도 오류가 없고, 저장된 생성기 이름을 덮지 않는다")
  void reRunKeepsGenerators() {
    createLegacyTable();
    runSchemaUpdate();
    jdbc.update("update %s.postcards set generator = 'cloudflare' where id = 1".formatted(schema));

    runSchemaUpdate();

    assertThat(generators()).containsOnly(Map.entry(1L, "cloudflare"), Map.entry(2L, "fake"));
    assertThat(newColumns()).hasSize(2);
  }

  @Test
  @DisplayName("#125-S5 질문 원문 열을 추가해도 완성된 일기 엽서의 상세와 목록 값이 보존된다")
  void preservesCompletedDiaryAfterQuestionColumnAdded() throws Exception {
    long pet = pets.create(new CreatePetCommand(100L, "콩이", "DOG", null, null)).petId();
    jdbc.execute("alter table " + schema + ".postcards drop column source_question");
    jdbc.update("""
        insert into %s.postcards (id, pet_id, owner_member_id, source_kind, source_id,
          source_content, source_pet_species, title, text, status, image_key, image_content_type,
          requested_on, created_at, completed_at)
        values (1, ?, 100, 'DIARY', 7, '공원 산책', 'DOG', '콩이와 함께한 작은 순간', '공원 산책',
          'COMPLETED', '1.png', 'image/png', date '2026-11-21',
          timestamptz '2026-11-21 03:00:00Z', timestamptz '2026-11-21 03:01:00Z')
        """.formatted(schema), pet);

    runSchemaUpdate();

    assertThat(jdbc.queryForObject(
        "select source_question from " + schema + ".postcards where id=1", String.class)).isNull();
    String item = """
        {"postcardId":1,"petId":%d,"source":{"kind":"DIARY","id":7},"status":"COMPLETED",
         "title":"콩이와 함께한 작은 순간","text":"공원 산책","note":null,
         "imageUrl":"/api/v1/postcards/1/image?petId=%d","createdAt":"2026-11-21T03:00:00Z",
         "completedAt":"2026-11-21T03:01:00Z","errorMessage":null}
        """.formatted(pet, pet);
    // 두 HTTP 요청이 이관한 테이블을 읽도록 이 트랜잭션에서만 스키마를 바꾼다.
    var tx = transactions.getTransaction(null);
    try {
      jdbc.execute("set local search_path to " + schema + ", public");
      var owner = jwt().jwt(j -> j.subject("100"));
      mvc.perform(get("/api/v1/postcards/1?petId=" + pet).with(owner))
          .andExpect(status().isOk())
          .andExpect(content().json(item, JsonCompareMode.STRICT));
      mvc.perform(get("/api/v1/postcards?petId=" + pet).with(owner))
          .andExpect(status().isOk())
          .andExpect(content().json("{\"items\":[" + item + "],\"nextCursor\":null}", JsonCompareMode.STRICT));
    } finally {
      transactions.rollback(tx);
    }
  }

  @Test
  @DisplayName("#125-S5 원본 종류 제약 스크립트를 두 번 실행해도 일기 엽서가 남고 질문 답변 엽서가 저장된다")
  void replacesLegacySourceKindCheck() throws Exception {
    jdbc.execute("create table " + schema + ".pets (id bigint primary key)");
    jdbc.update("insert into " + schema + ".pets values (10)");
    jdbc.execute(
        """
        alter table %s.postcards
          drop constraint if exists postcards_source_kind_check,
          add constraint postcards_source_kind_check check (source_kind = 'DIARY')
        """
            .formatted(schema));
    insert(1, "DIARY", "공원 산책");
    String selectLegacy = "select * from " + schema + ".postcards where id = 1";
    var legacy = jdbc.queryForMap(selectLegacy);

    String sql =
        new ClassPathResource("db/postcard-schema.sql").getContentAsString(StandardCharsets.UTF_8);
    var transaction = new TransactionTemplate(transactions);
    for (int run = 0; run < 2; run++) {
      transaction.executeWithoutResult(status -> {
        jdbc.execute("set local search_path to " + schema);
        jdbc.execute(sql);
      });
    }

    assertThat(jdbc.queryForMap(selectLegacy)).isEqualTo(legacy);
    insert(2, "QUESTION_ANSWER", "바닷가");
    assertThat(jdbc.queryForObject(
        "select source_kind from " + schema + ".postcards where id = 2", String.class))
        .isEqualTo("QUESTION_ANSWER");
  }
}
