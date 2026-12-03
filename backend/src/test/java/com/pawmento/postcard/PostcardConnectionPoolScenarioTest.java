package com.pawmento.postcard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(
    properties = {
      "spring.datasource.hikari.maximum-pool-size=2",
      "spring.datasource.hikari.connection-timeout=3000"
    })
class PostcardConnectionPoolScenarioTest extends QuestionAnswerPostcardScenarioSupport {
  @Autowired HikariDataSource dataSource;

  @Test
  @DisplayName("#125-S6 연결 하나로 요청")
  void acceptsQuestionAnswerWithOneAvailableConnection() throws Exception {
    long owner = member(), pet = pet(owner, "GARDEN");
    long answer = answer(owner, pet, answerAsset(owner, pet, false));
    assertThat(dataSource.getMaximumPoolSize()).isEqualTo(2);

    try (var held = dataSource.getConnection()) {
      request(owner, pet, answerSource(answer)).andExpect(status().isAccepted());
    }
  }
}
