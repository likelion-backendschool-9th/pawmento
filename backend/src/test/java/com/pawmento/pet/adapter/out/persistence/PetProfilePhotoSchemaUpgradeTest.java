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

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"})
class PetProfilePhotoSchemaUpgradeTest {

	@Autowired
	private DataSource dataSource;

	@Test
	@DisplayName("#627-S1 [이관] 사진이 있는 프로필을 보존하고 무사진 저장을 거절한다")
	void requiresProfilePhotoWithoutDiscardingExistingProfiles() throws Exception {
		String migration = new ClassPathResource("db/pet-profile-photo-required.sql")
				.getContentAsString(StandardCharsets.UTF_8);
		try (var connection = dataSource.getConnection(); var sql = connection.createStatement()) {
			connection.setAutoCommit(false);
			try {
				sql.execute("create temporary table pets (id bigint primary key, profile_photo_asset_id bigint)");
				sql.executeUpdate("insert into pets values (1, 101), (2, null)");

				var beforeMigration = connection.setSavepoint();
				assertThatThrownBy(() -> sql.execute(migration))
						.isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("23502"));
				connection.rollback(beforeMigration);

				// 검증용 기존 행에 사진을 연결한 뒤 같은 제약을 재실행한다.
				sql.executeUpdate("update pets set profile_photo_asset_id = 102 where id = 2");
				sql.execute(migration);
				sql.execute(migration);
				try (var rows = sql.executeQuery("select id, profile_photo_asset_id from pets order by id")) {
					assertThat(rows.next()).isTrue();
					assertThat(rows.getLong("id")).isEqualTo(1L);
					assertThat(rows.getLong("profile_photo_asset_id")).isEqualTo(101L);
					assertThat(rows.next()).isTrue();
					assertThat(rows.getLong("id")).isEqualTo(2L);
					assertThat(rows.getLong("profile_photo_asset_id")).isEqualTo(102L);
					assertThat(rows.next()).isFalse();
				}

				assertThatThrownBy(() -> sql.executeUpdate("insert into pets (id) values (3)"))
						.isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("23502"));
			}
			finally {
				connection.rollback();
			}
		}
	}
}
