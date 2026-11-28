package com.pawmento.media.adapter.out.storage;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class MediaParserPropertiesTest {
  final ApplicationContextRunner context =
      new ApplicationContextRunner()
          .withInitializer(
              new org.springframework.boot.test.context.ConfigDataApplicationContextInitializer())
          .withUserConfiguration(Config.class);

  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(MediaParserProperties.class)
  static class Config {}

  @Test
  @DisplayName("#268-S3 기존 파서 기본값은 유지하고 음성 변환 CPU·경과 시간은 45·60초다")
  void defaults() {
    context.run(
        c -> {
          assertThat(c).hasNotFailed();
          var p = c.getBean(MediaParserProperties.class);
          assertThat(p.timeoutSeconds()).isEqualTo(30);
          assertThat(p.audioConversionCpuSeconds()).isEqualTo(45);
          assertThat(p.audioConversionTimeoutSeconds()).isEqualTo(60);
        });
  }

  @ParameterizedTest
  @CsvSource({"0,60", "61,60", "45,0", "45,61", "45,44"})
  @DisplayName("#268-S3 음성 예산 범위 초과와 CPU>경과 시간은 시작 시 거부한다")
  void invalid(int cpu, int timeout) {
    context
        .withPropertyValues(
            "pawmento.media.parser.audio-conversion-cpu-seconds=" + cpu,
            "pawmento.media.parser.audio-conversion-timeout-seconds=" + timeout)
        .run(c -> assertThat(c).hasFailed());
  }

  @Test
  @DisplayName("#268-S3 음성 예산과 기존 파서 경과 시간을 독립적으로 설정한다")
  void independent() {
    context
        .withPropertyValues(
            "pawmento.media.parser.timeout-seconds=3",
            "pawmento.media.parser.audio-conversion-cpu-seconds=10",
            "pawmento.media.parser.audio-conversion-timeout-seconds=20")
        .run(
            c -> {
              assertThat(c).hasNotFailed();
              var p = c.getBean(MediaParserProperties.class);
              assertThat(p.timeoutSeconds()).isEqualTo(3);
              assertThat(p.audioConversionCpuSeconds()).isEqualTo(10);
              assertThat(p.audioConversionTimeoutSeconds()).isEqualTo(20);
            });
  }

  @Test
  @DisplayName("#268-S3 문서의 환경 변수 이름으로 음성 변환 예산을 바인딩한다")
  void documentedEnvironmentNames() {
    context
        .withInitializer(
            c ->
                c.getEnvironment()
                    .getPropertySources()
                    .addFirst(
                        new org.springframework.core.env.SystemEnvironmentPropertySource(
                            "test-environment",
                            java.util.Map.of(
                                "PAWMENTO_MEDIA_PARSER_AUDIO_CONVERSION_CPU_SECONDS", "12",
                                "PAWMENTO_MEDIA_PARSER_AUDIO_CONVERSION_TIMEOUT_SECONDS", "18"))))
        .run(
            c -> {
              assertThat(c).hasNotFailed();
              var p = c.getBean(MediaParserProperties.class);
              assertThat(p.audioConversionCpuSeconds()).isEqualTo(12);
              assertThat(p.audioConversionTimeoutSeconds()).isEqualTo(18);
              assertThat(p.timeoutSeconds()).isEqualTo(30);
            });
  }
}
