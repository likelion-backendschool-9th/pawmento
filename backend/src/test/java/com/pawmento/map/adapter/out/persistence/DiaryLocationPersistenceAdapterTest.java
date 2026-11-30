package com.pawmento.map.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;


import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.map.domain.DiaryLocationState;
import com.pawmento.map.domain.DiaryLocationValue;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

// 시나리오는 docs/map/memory-location.md(#19)와 docs/map/photo-location.md(#44)에 있다. 영역·경계·다른 반려동물과 회원·500개 제한·잘못 저장된 행은 MapPinScenarioTest가,
// 핀 삭제는 DiaryLocationScenarioTest가, 출처·revision 열의 기본값은 DiaryLocationSchemaUpgradeTest가 확인한다.
// 여기에는 저장소가 지키는 규칙(저장·재저장, 유일 제약, 삭제, 잠금 뒤 다시 읽기)만 남긴다.
// 진짜 PostgreSQL에서 확인하고, 각 테스트가 끝나면 되돌린다
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
@Transactional
class DiaryLocationPersistenceAdapterTest {

	private static final long MEMBER = 1L;
	private static final long PET = 10L;

	@Autowired
	private DiaryLocationPersistenceAdapter adapter;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@PersistenceContext
	private EntityManager entityManager;

	// 같은 트랜잭션의 영속성 컨텍스트에서 읽으면 DB가 아니라 메모리에 있는 엔티티가 돌아온다.
	// 저장한 뒤에는 DB에 반영하고 컨텍스트를 비워서, 다음 조회가 실제 행을 읽게 한다
	private void flushAndClear() {
		entityManager.flush();
		entityManager.clear();
	}

	private Long insert(long diaryId, long petId, long memberId, DiaryLocationValue value) {
		adapter.lock(diaryId);
		adapter.write(diaryId, petId, memberId, 0, value);
		return adapter.read(diaryId).orElseThrow().rowId();
	}

	private Long save(long diaryId, long petId, long memberId, double latitude, double longitude) {
		Long id = insert(diaryId, petId, memberId, new DiaryLocationValue(latitude, longitude, null));
		flushAndClear();
		return id;
	}

	@Test
	@DisplayName("#19-S1 위치를 저장하고 기록 번호로 다시 읽으면 같은 값이고, 위치가 없는 기록은 빈 값을 받는다. 같은 기록에 다시 저장하면 새로 쌓이지 않고 바뀐다")
	void saveAndLoad() {
		Long id = insert(100L, PET, MEMBER, new DiaryLocationValue(37.4979, 127.0276, "강남역"));
		flushAndClear();

		DiaryLocationState loaded = adapter.read(100L).orElseThrow();

		assertThat(id).isNotNull();
		assertThat(loaded.rowId()).isEqualTo(id);
		assertThat(loaded.diaryId()).isEqualTo(100L);
		assertThat(loaded.petId()).isEqualTo(PET);
		assertThat(loaded.createdBy()).isEqualTo(MEMBER);
		assertThat(loaded.latitude()).isEqualTo(37.4979);
		assertThat(loaded.longitude()).isEqualTo(127.0276);
		assertThat(loaded.placeName()).isEqualTo("강남역");
		// 위치가 없는 기록은 빈 값을 받는다
		assertThat(adapter.read(999L)).isEmpty();

		// 같은 기록에 다시 저장하면 새로 쌓이지 않고 바뀐다
		adapter.lock(100L);
		adapter.write(100L, PET, MEMBER, 1, new DiaryLocationValue(35.1796, 129.0756, "부산"));
		flushAndClear();
		var updated = adapter.read(100L).orElseThrow();
		assertThat(updated.rowId()).isEqualTo(id);
		assertThat(updated.placeName()).isEqualTo("부산");
		assertThat(updated.latitude()).isEqualTo(35.1796);
		assertThat(updated.longitude()).isEqualTo(129.0756);
		assertThat(updated.revision()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("select count(*) from diary_location", Long.class)).isEqualTo(1L);
	}

	@Test
	@DisplayName("#19-S1 같은 기록의 중복 행은 DB 유일 제약이 막는다")
	void uniquePerRecord() {
		save(100L, PET, MEMBER, 37, 127);
		assertThatThrownBy(() -> jdbcTemplate.update("""
			insert into diary_location(diary_id,pet_id,created_by,latitude,longitude,created_at,updated_at)
			values(100,10,1,36,128,now(),now())
			""")).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("#19-S4 위치를 지우면 읽히지 않고, 지울 위치가 없어도 오류가 아니다")
	void delete() {
		save(100L, PET, MEMBER, 37.0, 127.0);

		adapter.remove(100L);
		adapter.remove(100L);

		assertThat(adapter.read(100L)).isEmpty();
	}

	@Test
	@DisplayName("#44-S6 [동시성] 잠금 후에는 미리 읽어 둔 엔티티도 최신 DB 관측 상태로 갱신한다")
	void lockRefreshesPreviouslyReadEntity() {
		save(701L, PET, MEMBER, 37, 127);
		assertThat(adapter.read(701L).orElseThrow().revision()).isZero();
		jdbcTemplate.update("update diary_location set source_revision=5 where diary_id=701");
		assertThat(adapter.lock(701L).orElseThrow().revision()).isEqualTo(5);
		assertThat(adapter.read(701L).orElseThrow().revision()).isEqualTo(5);
	}
}
