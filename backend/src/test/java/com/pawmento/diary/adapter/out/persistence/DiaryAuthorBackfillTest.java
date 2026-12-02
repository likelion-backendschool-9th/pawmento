package com.pawmento.diary.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.pawmento.diary.application.exception.*;
import com.pawmento.diary.application.port.out.LoadDiaryAuthorNameForBackfillPort;
import com.pawmento.diary.domain.DiaryAuthorName;
import com.pawmento.diary.domain.exception.InvalidDiaryAuthorNameException;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

class DiaryAuthorBackfillTest {
  static PostgreSQLContainer postgres;
  JdbcTemplate jdbc;
  TransactionTemplate tx;

  @BeforeAll
  static void start() {
    postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:18-alpine"));
    postgres.start();
  }

  @AfterAll
  static void stop() {
    postgres.stop();
  }

  @BeforeEach
  void setup() {
    var ds =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(ds);
    tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
    jdbc.execute("drop table if exists diary_entries");
    jdbc.execute(
        "create table diary_entries(id bigint primary key, created_by bigint not null,"
            + " author_name_snapshot varchar(255), content text, version bigint not null,"
            + " created_at timestamptz)");
    jdbc.update(
        "insert into diary_entries values(1,10,null,'원본',7,'2026-11-17T00:00:00Z'),"
            + "(2,10,null,'원본2',2,'2026-11-18T00:00:00Z'),"
            + "(3,20,null,'없는 회원',0,'2026-11-18T00:00:00Z'),"
            + "(4,10,'기존 이름','기존 스냅샷',3,'2026-11-18T00:00:00Z')");
  }

  @Test
  @DisplayName("#32-S30 [이관] 이름 열 없는 스키마도 보강하며 회원별 이름·기존 스냅샷과 데이터를 재실행 때 보존한다")
  void preservesAndRepeats() {
    var author = mock(LoadDiaryAuthorNameForBackfillPort.class);
    when(author.loadNameForBackfill(10L)).thenReturn(Optional.of(new DiaryAuthorName("현재 이름")));
    when(author.loadNameForBackfill(20L)).thenReturn(Optional.empty());
    var before =
        jdbc.queryForList(
            "select id,created_by,content,version,created_at from diary_entries order by id");
    tx.executeWithoutResult(s -> DiaryAuthorBackfill.run(jdbc, author));
    tx.executeWithoutResult(s -> DiaryAuthorBackfill.run(jdbc, author));
    assertThat(
            jdbc.queryForList(
                "select author_name_snapshot from diary_entries order by id", String.class))
        .containsExactly("현재 이름", "현재 이름", "알 수 없는 작성자", "기존 이름");
    assertThat(
            jdbc.queryForList(
                "select id,created_by,content,version,created_at from diary_entries order by id"))
        .isEqualTo(before);
    verify(author, times(1)).loadNameForBackfill(10L);
    verify(author, times(1)).loadNameForBackfill(20L);
    assertThatThrownBy(
            () -> jdbc.update("insert into diary_entries(id,created_by,version) values(5,10,0)"))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    assertThatThrownBy(
            () -> jdbc.update("update diary_entries set author_name_snapshot=' ' where id=1"))
        .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class);
    tx.executeWithoutResult(
        s -> {
          jdbc.execute(
              "create temporary table diary_entries on commit drop as"
                  + " select id,created_by,content,version,created_at from diary_entries");
          DiaryAuthorBackfill.run(jdbc, id -> Optional.of(new DiaryAuthorName("작성자")));
          assertThat(jdbc.queryForList("select author_name_snapshot from diary_entries", String.class))
              .containsOnly("작성자")
              .hasSize(4);
        });
  }

  @Test
  @DisplayName("#32-S30 [장애] 빈 이름이나 이름 조회 장애는 이관을 롤백하고 재시도할 수 있게 남긴다")
  void rollsBackOnFailure() {
    for (var error :
        List.of(
            new DiaryAuthorMemberNameInvalidException(new InvalidDiaryAuthorNameException()),
            new DiaryPersistenceUnavailableException(new IllegalStateException("test outage")))) {
      LoadDiaryAuthorNameForBackfillPort author =
          id -> {
            if (id == 20L) throw error;
            return Optional.of(new DiaryAuthorName("조회 이름"));
          };
      assertThatThrownBy(() -> tx.executeWithoutResult(s -> DiaryAuthorBackfill.run(jdbc, author)))
          .as("이관 실패=%s", error.getClass().getSimpleName())
          .isSameAs(error);
      assertThat(
              jdbc.queryForList(
                  "select author_name_snapshot from diary_entries order by id", String.class))
          .as("이관 실패=%s", error.getClass().getSimpleName())
          .containsExactly(null, null, null, "기존 이름");
    }
    tx.executeWithoutResult(s -> DiaryAuthorBackfill.run(jdbc, id -> Optional.of(new DiaryAuthorName("재시도 이름"))));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from diary_entries where author_name_snapshot is null",
                Long.class))
        .isZero();
  }
}
