package com.pawmento.member.adapter.out.persistence;

import java.util.Properties;

import javax.sql.DataSource;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

// 회원 위치 게이트 전용 연결 풀. 게이트를 외부 요청 동안 쥐어도 업무 연결 풀을 쓰지 않는다 (#597 경합 8).
// DataSource 타입으로 등록하면 기본 DB 자동 설정이 꺼지므로 감싸는 타입으로 둔다 (DiaryLocationDisclosureGate와 같은 설정)
record MemberLocationGatePool(HikariDataSource dataSource) {

	void close() {
		dataSource.close();
	}

	@Configuration(proxyBeanMethods = false)
	static class Setup {

		@Bean(destroyMethod = "close")
		MemberLocationGatePool memberLocationGatePool(DataSource source) {
			if (!(source instanceof HikariDataSource main)) {
				throw new IllegalStateException("회원 위치 게이트는 HikariDataSource가 필요합니다.");
			}
			HikariConfig config = new HikariConfig();
			config.setJdbcUrl(main.getJdbcUrl());
			config.setUsername(main.getUsername());
			config.setPassword(main.getPassword());
			Properties properties = new Properties();
			properties.putAll(main.getDataSourceProperties());
			properties.setProperty("ApplicationName", "pawmento-member-location-gate");
			config.setDataSourceProperties(properties);
			config.setPoolName("member-location-gate");
			config.setMaximumPoolSize(4);
			config.setMinimumIdle(0);
			config.setConnectionTimeout(1000);
			config.setInitializationFailTimeout(-1);
			return new MemberLocationGatePool(new HikariDataSource(config));
		}
	}
}
