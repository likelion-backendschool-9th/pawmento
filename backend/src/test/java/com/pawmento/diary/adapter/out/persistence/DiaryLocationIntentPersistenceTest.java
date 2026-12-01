package com.pawmento.diary.adapter.out.persistence;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.exception.DiaryLocationDataInvalidException;
import com.pawmento.diary.domain.DiaryEntry;
import com.pawmento.diary.domain.DiaryLocationIntent;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.List;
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
class DiaryLocationIntentPersistenceTest {
  @Autowired DiaryEntryPersistenceAdapter adapter;
  @Autowired CreatePetUseCase pets;
  @Autowired EntityManager em;
  @Autowired JdbcTemplate jdbc;
  private final Instant now = Instant.parse("2026-11-17T15:00:00Z");

  private DiaryEntry create() {
    long pet = pets.create(new CreatePetCommand(9001L, "보리", "DOG", null, null)).petId();
    return adapter.save(
        DiaryEntry.create(
            pet,
            9001L,
            "산책",
            LocalDate.of(2026, 11, 17),
            now,
            false,
            new com.pawmento.diary.domain.DiaryAuthorName("위치 작성자"),
            new com.pawmento.diary.domain.DiaryTitle("테스트 일기")));
  }

  private DiaryEntry reload(long id) {
    em.clear();
    return adapter.findById(id).orElseThrow();
  }

  @Test
  @DisplayName("#44-S13 [경계] double precision은 0 부호만 정규화하고 이웃한 좌표도 서로 다른 값으로 왕복한다")
  void roundTripsExactCoordinates() {
    var entry = create();
    DiaryLocationIntent previous = null;
    for (double latitude : new double[] {-0.0, 0.0, 37.0, Math.nextUp(37.0), -89.99999999999999, 90}) {
      double longitude = latitude == 0.0 ? latitude : -179.99999999999997;
      var intent = DiaryLocationIntent.manual(latitude, longitude, null);
      if (latitude == 0.0) {
        assertThat(Double.doubleToLongBits(intent.latitude())).as("입력 위도=%s", latitude).isZero();
        assertThat(Double.doubleToLongBits(intent.longitude())).as("입력 경도=%s", longitude).isZero();
      }
      entry.changeLocation(9001L, intent, now);
      entry = reload(adapter.save(entry).getId());
      var restored = entry.getLocationIntent();
      assertThat(Double.doubleToLongBits(restored.latitude()))
          .as("위도=%s", latitude)
          .isEqualTo(Double.doubleToLongBits(latitude == 0.0 ? 0.0 : latitude));
      assertThat(Double.doubleToLongBits(restored.longitude()))
          .as("경도=%s (위도=%s)", longitude, latitude)
          .isEqualTo(Double.doubleToLongBits(longitude == 0.0 ? 0.0 : longitude));
      if (latitude == 0.0 && previous != null)
        assertThat(restored).as("위도=%s", latitude).isEqualTo(previous);
      if (latitude == Math.nextUp(37.0))
        assertThat(restored).as("위도=%s", latitude).isNotEqualTo(previous);
      previous = restored;
    }
  }

  @Test
  @DisplayName("#44-S13 [이관] 스키마 반복 적용은 미이관 원본·핀을 보존하고 백필은 정상 핀과 revision을 맞춘다")
  void backfillAndRepeat() throws Exception {
    var legacy = create();
    jdbc.update("update diary_entries set location_mode=null where id=?", legacy.getId());
    jdbc.update(
        "insert into"
            + " diary_location(diary_id,pet_id,created_by,latitude,longitude,place_name,created_at,updated_at)"
            + " values(?,?,?,?,?,?,?,?)",
        legacy.getId(),
        legacy.getPetId(),
        9001L,
        37.5,
        127.5,
        "기존 공원",
        java.sql.Timestamp.from(now),
        java.sql.Timestamp.from(now));
    var pin = jdbc.queryForMap("select * from diary_location where diary_id=?", legacy.getId());
    String sql =
        new ClassPathResource("db/diary-schema.sql").getContentAsString(StandardCharsets.UTF_8);
    jdbc.execute(sql);
    jdbc.execute(sql);
    jdbc.execute(
        (org.springframework.jdbc.core.ConnectionCallback<Void>)
            connection -> {
              var point = connection.setSavepoint();
              try (var statement =
                  connection.prepareStatement(
                      "update diary_entries set location_mode=null,location_latitude=37.5 where"
                          + " id=?")) {
                statement.setLong(1, legacy.getId());
                assertThatThrownBy(statement::executeUpdate)
                    .isInstanceOf(java.sql.SQLException.class)
                    .extracting("SQLState")
                    .isEqualTo("23514");
              } finally {
                connection.rollback(point);
                connection.releaseSavepoint(point);
              }
              return null;
            });
    var legacyLoaded = reload(legacy.getId());
    assertThat(legacyLoaded.getLocationIntent()).isNull();
    legacyLoaded.edit(9001L, "본문 수정", null, now.plusSeconds(1));
    adapter.save(legacyLoaded);
    assertThat(reload(legacy.getId()).getLocationIntent()).isNull();
    assertThat(jdbc.queryForMap("select * from diary_location where diary_id=?", legacy.getId()))
        .isEqualTo(pin);
    assertThat(
            jdbc.queryForObject(
                "select data_type from information_schema.columns where table_name='diary_entries'"
                    + " and column_name='location_latitude'",
                String.class))
        .isEqualTo("double precision");

    var entry = create();
    jdbc.update("update diary_entries set location_mode=null,version=5 where id=?", entry.getId());
    jdbc.update(
        "insert into"
            + " diary_location(diary_id,pet_id,created_by,latitude,longitude,place_name,created_at,updated_at)"
            + " values(?,?,?,?,?,?,?,?)",
        entry.getId(),
        entry.getPetId(),
        9001L,
        -0.0,
        127.123456789,
        "공원",
        java.sql.Timestamp.from(now),
        java.sql.Timestamp.from(now));
    var before =
        jdbc.queryForMap(
            "select created_at,updated_at,id from diary_location where diary_id=?", entry.getId());
    DiaryLocationBackfill.run(jdbc);
    DiaryLocationBackfill.run(jdbc);
    var loaded = reload(entry.getId());
    assertThat(loaded.getLocationIntent())
        .isEqualTo(DiaryLocationIntent.manual(0.0, 127.123456789, "공원"));
    assertThat(loaded.getVersion()).isEqualTo(5);
    assertThat(
            jdbc.queryForObject(
                "select source_revision from diary_location where diary_id=?",
                Long.class,
                entry.getId()))
        .isEqualTo(5L);
    assertThat(
            jdbc.queryForMap(
                "select created_at,updated_at,id from diary_location where diary_id=?",
                entry.getId()))
        .isEqualTo(before);
    loaded.changeLocation(9001L, DiaryLocationIntent.none(), now.plusSeconds(1));
    adapter.save(loaded);
    DiaryLocationBackfill.run(jdbc);
    assertThat(reload(entry.getId()).getLocationIntent()).isEqualTo(DiaryLocationIntent.none());
  }

  @Test
  @DisplayName("#44-S13 [이관] 아이·작성자 충돌과 부모 없는 핀은 원래 데이터와 미이관 상태를 보존하고 이관을 중단한다")
  void refusesInitialConflict() {
    var first = create();
    var second = create();
    jdbc.update(
        "update diary_entries set location_mode=null where id in (?,?)",
        first.getId(),
        second.getId());
    for (String conflict : List.of("아이", "작성자", "부모 없음")) {
      long id = conflict.equals("부모 없음") ? 9000000 + second.getId() : second.getId();
      long pet = conflict.equals("아이") ? first.getPetId() : second.getPetId();
      long author = conflict.equals("작성자") ? 9002L : 9001L;
      jdbc.update(
          """
          insert into diary_location(diary_id,pet_id,created_by,latitude,longitude,created_at,updated_at)
          values(?,?,?,1,2,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP)
          """,
          id, pet, author);
      var pin = jdbc.queryForMap("select * from diary_location where diary_id=?", id);
      assertThatThrownBy(() -> DiaryLocationBackfill.run(jdbc))
          .as("이관 충돌=%s", conflict)
          .isInstanceOf(DiaryLocationDataInvalidException.class);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from diary_entries where id in (?,?) and location_mode is null",
                  Long.class,
                  first.getId(),
                  second.getId()))
          .as("이관 충돌=%s", conflict)
          .isEqualTo(2L);
      assertThat(jdbc.queryForMap("select * from diary_location where diary_id=?", id))
          .as("이관 충돌=%s", conflict)
          .isEqualTo(pin);
      jdbc.update("delete from diary_location where diary_id=?", id);
    }
  }
}
