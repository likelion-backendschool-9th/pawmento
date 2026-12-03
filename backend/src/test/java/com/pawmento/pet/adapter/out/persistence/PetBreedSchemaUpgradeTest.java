package com.pawmento.pet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"})
class PetBreedSchemaUpgradeTest {
	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	@Qualifier("petSchema")
	private InitializingBean petSchema;

	@Test
	@Transactional
	@DisplayName("#516-S3 [이관] 기존 품종 컬럼만 제거하며 재실행 후에도 프로필을 보존한다")
	void removesBreedAndPreservesProfilesOnRepeatedInitialization() throws Exception {
		String breedColumns = """
				select count(*) from pg_attribute
				where attrelid = 'pets'::regclass and attname = 'breed' and not attisdropped
				""";
		String profiles = "select to_jsonb(p)::text from pets p order by id";
		assertThat(jdbc.queryForObject(breedColumns, Integer.class)).isZero();

		jdbc.execute("alter table pets add column breed varchar(100)");
		jdbc.update("""
				insert into pets (owner_member_id, name, tag, species, custom_species_name, breed,
						birthday, birth_year, birth_month, mode, version)
				values (1, '콩이', 'breed1', 'CUSTOM', '저빌', '이전 품종', null, 2021, 4, 'GARDEN', 3),
				       (2, '보리', 'breed2', 'OTHER', null, '이전 분류', date '2020-05-12', null, null, 'ACTIVE', 0)
				""");
		var before = jdbc.queryForList(
				"select (to_jsonb(p) - 'breed')::text from pets p order by id", String.class);

		petSchema.afterPropertiesSet();
		assertThat(jdbc.queryForObject(breedColumns, Integer.class)).isZero();
		assertThat(jdbc.queryForList(profiles, String.class)).isEqualTo(before);

		petSchema.afterPropertiesSet();
		assertThat(jdbc.queryForObject(breedColumns, Integer.class)).isZero();
		assertThat(jdbc.queryForList(profiles, String.class)).isEqualTo(before);
	}
}
