package com.pawmento.pet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"})
@AutoConfigureMockMvc
class PetBreedSchemaUpgradeTest {
	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	@Qualifier("petSchema")
	private InitializingBean petSchema;

	@Autowired
	private MockMvc mvc;

	@Test
	@Transactional
	@DisplayName("#516-S3 [이관] 품종 컬럼 제거를 재실행해도 기존 프로필을 보존하고 API에서 조회한다")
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

		Long customPetId = jdbc.queryForObject("select id from pets where tag = 'breed1'", Long.class);
		Long legacyPetId = jdbc.queryForObject("select id from pets where tag = 'breed2'", Long.class);
		mvc.perform(get("/api/v1/pets").with(jwt().jwt(token -> token.subject("1"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].petId").value(customPetId))
				.andExpect(jsonPath("$[0].name").value("콩이"))
				.andExpect(jsonPath("$[0].species").value("CUSTOM"))
				.andExpect(jsonPath("$[0].customSpeciesName").value("저빌"))
				.andExpect(jsonPath("$[0].breed").doesNotHaveJsonPath());
		mvc.perform(get("/api/v1/pets/{petId}", customPetId).with(jwt().jwt(token -> token.subject("1"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.species").value("CUSTOM"))
				.andExpect(jsonPath("$.customSpeciesName").value("저빌"))
				.andExpect(jsonPath("$.birthMonth").value(4))
				.andExpect(jsonPath("$.mode").value("GARDEN"))
				.andExpect(jsonPath("$.breed").doesNotHaveJsonPath());
		mvc.perform(get("/api/v1/pets/{petId}", legacyPetId).with(jwt().jwt(token -> token.subject("2"))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.species").value("OTHER"))
				.andExpect(jsonPath("$.birthday").value("2020-05-12"))
				.andExpect(jsonPath("$.breed").doesNotHaveJsonPath());
	}
}
