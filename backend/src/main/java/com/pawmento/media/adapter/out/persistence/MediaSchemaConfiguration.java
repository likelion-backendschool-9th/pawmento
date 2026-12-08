package com.pawmento.media.adapter.out.persistence;

import jakarta.persistence.EntityManagerFactory;
import java.nio.charset.StandardCharsets;
import javax.sql.DataSource;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// ddl-auto update는 기존 enum CHECK에 새 용도를 추가하지 않는다.
@Configuration(proxyBeanMethods = false)
class MediaSchemaConfiguration {
  @Bean
  InitializingBean mediaSchema(
      EntityManagerFactory entityManagerFactory,
      DataSource dataSource,
      PlatformTransactionManager transactionManager) {
    return () -> {
      var sql =
          new ClassPathResource("db/media-schema.sql").getContentAsString(StandardCharsets.UTF_8);
      var locationSql =
          new ClassPathResource("db/media-location-consent-schema.sql")
              .getContentAsString(StandardCharsets.UTF_8);
      var candidateSql =
          new ClassPathResource("db/media-location-candidate-schema.sql")
              .getContentAsString(StandardCharsets.UTF_8);
      new TransactionTemplate(transactionManager)
          .executeWithoutResult(
              status -> {
                var jdbc = new JdbcTemplate(dataSource);
                jdbc.execute(sql);
                jdbc.execute(locationSql);
                jdbc.execute(candidateSql);
                jdbc.update("""
                    insert into media_reconciliation_cursor (id, after_id, revision)
                    values (1, 0, 0) on conflict (id) do nothing
                    """);
              });
    };
  }
}
