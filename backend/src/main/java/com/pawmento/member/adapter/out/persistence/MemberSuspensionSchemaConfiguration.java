package com.pawmento.member.adapter.out.persistence;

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

// ddl-auto update는 내림차순 인덱스와 CHECK 제약을 만들지 않는다. 테이블 생성 뒤 적용한다 (LocationUsageSchemaConfiguration과 같음)
@Configuration(proxyBeanMethods = false)
class MemberSuspensionSchemaConfiguration {

	@Bean
	InitializingBean memberSuspensionSchema(EntityManagerFactory entityManagerFactory, DataSource dataSource,
			PlatformTransactionManager transactionManager) {
		return () -> {
			String sql = new ClassPathResource("db/member-suspension-schema.sql").getContentAsString(StandardCharsets.UTF_8);
			new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> new JdbcTemplate(dataSource).execute(sql));
		};
	}

}
