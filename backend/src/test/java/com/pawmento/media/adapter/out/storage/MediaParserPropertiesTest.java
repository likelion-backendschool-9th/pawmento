package com.pawmento.media.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class MediaParserPropertiesTest {
  static ApplicationContextRunner parserContext() {
    return new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(Config.class);
  }

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(MediaParserProperties.class)
  static class Config {}

  @ParameterizedTest
  @CsvSource({
    "0,60,false",
    "1,60,true",
    "61,60,false",
    "60,60,true",
    "45,0,false",
    "1,0,false",
    "1,1,true",
    "45,61,false",
    "45,60,true",
    "45,44,false",
    "45,45,true"
  })
  @DisplayName("#268-S3 [경계] 음성 예산은 1~60초이고 CPU 제한은 경과 제한 이하다")
  void validatesBudgetBoundaries(int cpu, int timeout, boolean accepted) {
    parserContext()
        .withPropertyValues(
            "pawmento.media.parser.audio-conversion-cpu-seconds=" + cpu,
            "pawmento.media.parser.audio-conversion-timeout-seconds=" + timeout)
        .run(
            c -> {
              if (accepted) {
                assertThat(c).hasNotFailed();
                var configured = c.getBean(MediaParserProperties.class);
                assertThat(configured.audioConversionCpuSeconds()).isEqualTo(cpu);
                assertThat(configured.audioConversionTimeoutSeconds()).isEqualTo(timeout);
              } else {
                assertThat(c).hasFailed();
              }
            });
  }
}
