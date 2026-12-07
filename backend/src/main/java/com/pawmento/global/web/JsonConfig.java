package com.pawmento.global.web;

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// 요청 본문을 읽는 JsonMapper에 모르는 키 거절 처리기를 더한다 (#675)
@Configuration(proxyBeanMethods = false)
class JsonConfig {

  @Bean
  JsonMapperBuilderCustomizer rejectUnknownJsonKeys() {
    return builder -> builder.addHandler(new RejectUnknownJsonKeysHandler());
  }
}
