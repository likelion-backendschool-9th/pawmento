package com.pawmento.community.adapter.out.persistence;

import java.nio.charset.StandardCharsets;

import javax.sql.DataSource;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
class PostLikeSchemaConfiguration {

	// 외래 키를 걸지 않아 회원·글 하드 삭제를 막지 않는다
	@Bean
	InitializingBean postLikeSchema(DataSource dataSource, PlatformTransactionManager transactionManager) {
		return () -> {
			String sql = new ClassPathResource("db/post-like-schema.sql").getContentAsString(StandardCharsets.UTF_8);
			new TransactionTemplate(transactionManager)
				.executeWithoutResult(status -> new JdbcTemplate(dataSource).execute(sql));
		};
	}

}
