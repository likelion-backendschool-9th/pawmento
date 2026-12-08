package com.pawmento.map.adapter.out.persistence;

import java.nio.charset.StandardCharsets;

import javax.sql.DataSource;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import jakarta.persistence.EntityManagerFactory;

// ddl-auto update는 이미 만든 kind CHECK를 고치지 않는다. 테이블을 만든 뒤 배변·소변 행을 지우고 사진만 받게 바꾼다 (#979-S15).
// EntityManagerFactory를 받아 ddl-auto가 끝난 다음에 실행되게 한다 (MediaSchemaConfiguration과 같음)
@Configuration(proxyBeanMethods = false)
class WalkActivitySchemaConfiguration {

	@Bean
	InitializingBean walkActivitySchema(EntityManagerFactory entityManagerFactory, DataSource dataSource,
			PlatformTransactionManager transactionManager) {
		return () -> {
			var sql = new ClassPathResource("db/walk-activity-schema.sql").getContentAsString(StandardCharsets.UTF_8);
			new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> new JdbcTemplate(dataSource).execute(sql));
		};
	}

}
