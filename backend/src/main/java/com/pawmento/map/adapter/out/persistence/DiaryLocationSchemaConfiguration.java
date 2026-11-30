package com.pawmento.map.adapter.out.persistence;

import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import javax.sql.DataSource;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

// Hibernate update는 기존 enum CHECK를 확장하지 않으므로 지도 테이블 생성 뒤 적용한다.
@Configuration(proxyBeanMethods = false)
class DiaryLocationSchemaConfiguration {
  @Bean
  InitializingBean diaryLocationSchema(
      EntityManagerFactory entityManagerFactory, DataSource dataSource) {
    return () -> {
      var sql =
          new ClassPathResource("db/diary-location-schema.sql")
              .getContentAsString(StandardCharsets.UTF_8);
      new JdbcTemplate(dataSource).execute(sql);
    };
  }
}
