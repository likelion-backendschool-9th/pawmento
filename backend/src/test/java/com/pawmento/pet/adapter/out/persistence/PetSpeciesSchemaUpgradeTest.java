package com.pawmento.pet.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.pet.domain.PetSpecies;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
        "pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"})
class PetSpeciesSchemaUpgradeTest {
    @Autowired
    private DataSource dataSource;

    @Test
    @DisplayName("#85-S17 [이관] 이전 종류 제약을 재실행 가능한 제약으로 교체하고 기존 값을 보존한다")
    void upgradesExistingSpeciesConstraint() throws Exception {
        String migration = new ClassPathResource("db/pet-species-schema.sql").getContentAsString(StandardCharsets.UTF_8);
        try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
            sql.execute("create temporary table pets (id bigint generated always as identity, "
                    + "species varchar(16) not null check (species in ('DOG', 'CAT', 'OTHER')), "
                    + "custom_species_name varchar(100))");
            sql.executeUpdate("insert into pets (species) values ('DOG'), ('CAT'), ('OTHER')");
            sql.execute(migration);
            for (PetSpecies species : PetSpecies.values()) {
                try (var insert = connection.prepareStatement(
                        "insert into pets (species, custom_species_name) values (?, ?)")) {
                    insert.setString(1, species.name());
                    insert.setString(2, species == PetSpecies.CUSTOM ? "저빌" : null);
                    insert.executeUpdate();
                }
            }
            sql.execute(migration);
            try (var rows = sql.executeQuery("select species from pets order by id limit 3")) {
                for (String expected : new String[] {"DOG", "CAT", "OTHER"}) {
                    assertThat(rows.next()).isTrue();
                    assertThat(rows.getString(1)).isEqualTo(expected);
                }
            }
            for (String values : new String[] {"('CUSTOM', null)", "('CUSTOM', '   ')",
                    "('CUSTOM', '\u00a0\u3000\ufeff')", "('CUSTOM', '저빌\u2028친구')",
                    "('DOG', '저빌')", "('UNKNOWN', null)"}) {
                assertThatThrownBy(() -> sql.executeUpdate(
                        "insert into pets (species, custom_species_name) values " + values))
                        .isInstanceOf(SQLException.class);
            }
            sql.execute("drop table pg_temp.pets");
        }
    }
}
