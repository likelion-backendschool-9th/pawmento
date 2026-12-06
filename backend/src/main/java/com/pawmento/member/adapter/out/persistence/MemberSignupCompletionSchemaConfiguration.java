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

// ddl-auto update가 열을 만든 뒤, 기존 회원의 가입 완료 상태를 채우고 인덱스를 만든다 (#815).
// EntityManagerFactory를 받아 ddl-auto가 끝난 다음에 실행되게 한다 (LocationUsageSchemaConfiguration과 같음)
@Configuration(proxyBeanMethods = false)
class MemberSignupCompletionSchemaConfiguration {

	@Bean
	InitializingBean memberSignupCompletionSchema(EntityManagerFactory entityManagerFactory, DataSource dataSource,
			PlatformTransactionManager transactionManager) {
		return () -> {
			String sql = new ClassPathResource("db/member-signup-completion.sql")
				.getContentAsString(StandardCharsets.UTF_8);
			new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> new JdbcTemplate(dataSource).execute(sql));
		};
	}
}
