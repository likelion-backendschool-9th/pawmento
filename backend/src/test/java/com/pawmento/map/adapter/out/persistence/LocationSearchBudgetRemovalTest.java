package com.pawmento.map.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.TestcontainersConfiguration;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"})
@AutoConfigureMockMvc
class LocationSearchBudgetRemovalTest {
	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	@Qualifier("locationSearchBudgetRemoval")
	private InitializingBean removal;

	@Test
	@Transactional
	@DisplayName("#682-S1 [이관] 기존 DB의 호출 예산 테이블은 기동 설정이 지우고, 다시 기동해도 다른 테이블과 행은 그대로다")
	void dropsBudgetTableAndKeepsOtherDataOnRepeatedInitialization() throws Exception {
		String budgetTables = "select count(*) from pg_tables where tablename = 'map_location_search_budget'";
		String kept = "select to_jsonb(k)::text from location_search_removal_kept k order by id";
		jdbc.execute("create table map_location_search_budget (budget_key varchar(80) primary key, used integer not null)");
		jdbc.update("insert into map_location_search_budget values ('member:1:2026-12-04', 3)");
		jdbc.execute("create table location_search_removal_kept (id integer primary key, note varchar(20))");
		jdbc.update("insert into location_search_removal_kept values (1, '남는 행')");
		long pets = jdbc.queryForObject("select count(*) from pets", Long.class);
		var before = jdbc.queryForList(kept, String.class);

		removal.afterPropertiesSet();
		assertThat(jdbc.queryForObject(budgetTables, Integer.class)).isZero();
		assertThat(jdbc.queryForList(kept, String.class)).isEqualTo(before);

		removal.afterPropertiesSet();
		assertThat(jdbc.queryForObject(budgetTables, Integer.class)).isZero();
		assertThat(jdbc.queryForList(kept, String.class)).isEqualTo(before);
		assertThat(jdbc.queryForObject("select count(*) from pets", Long.class)).isEqualTo(pets);
	}
}
