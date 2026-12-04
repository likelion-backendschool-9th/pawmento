package com.pawmento.map.adapter.out.persistence;

import java.nio.charset.StandardCharsets;
import javax.sql.DataSource;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

// 중단한 다이어리 위치 검색(#568)의 호출 예산 테이블을 기존 DB에서 지운다 (#682)
@Configuration(proxyBeanMethods = false)
class LocationSearchBudgetRemovalConfiguration {
  @Bean
  InitializingBean locationSearchBudgetRemoval(DataSource dataSource) {
    return () -> {
      var sql = new ClassPathResource("db/map-location-search-budget-removal.sql")
          .getContentAsString(StandardCharsets.UTF_8);
      new JdbcTemplate(dataSource).execute(sql);
    };
  }
}
