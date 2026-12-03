package com.pawmento.global.error;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.pawmento.global.exception.*;
import java.time.Duration;
import org.junit.jupiter.api.*;
import org.slf4j.LoggerFactory;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;

class ServiceFailureResponseTest {
  private static final String PRIVATE = "https://provider.invalid/?query=secret-place&lat=37.123&key=secret-key";
  private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new ProbeController())
      .setControllerAdvice(new GlobalExceptionHandler()).build();

  @Test
  @DisplayName("#573-S1 자체 제한은 양의 대기 시간을 초로 올림해 429 고정 응답을 보낸다")
  void rateLimit() throws Exception {
    for (var row : new String[][] {{"1", "1"}, {"1000000000", "1"}, {"1100000000", "2"}}) {
      mvc.perform(get("/service/limited").param("nanos", row[0]))
          .andExpect(status().isTooManyRequests())
          .andExpect(header().string("Retry-After", row[1]))
          .andExpect(header().string("Cache-Control", "no-store"))
          .andExpect(content().json("""
              {"code":"RATE_LIMIT_EXCEEDED","message":"요청이 많아요. 잠시 후 다시 시도해 주세요."}
              """, org.springframework.test.json.JsonCompareMode.STRICT));
    }
  }

  @Test
  @DisplayName("#573-S2 외부 설정 누락처럼 원인이 없는 장애도 503 고정 응답이며 재시도 헤더를 추정하지 않는다")
  void externalUnavailable() throws Exception {
    mvc.perform(get("/service/unconfigured"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().doesNotExist("Retry-After"))
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(content().json("""
            {"code":"EXTERNAL_SERVICE_UNAVAILABLE","message":"외부 서비스에 연결하지 못했어요. 잠시 후 다시 시도해 주세요."}
            """, org.springframework.test.json.JsonCompareMode.STRICT));
  }

  @Test
  @DisplayName("#573-S3 [보안] 민감한 원인과 400 예외를 보존하되 응답·핸들러 로그에 노출하지 않는다")
  void preservesCauseWithoutDisclosure() throws Exception {
    Logger logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    var logs = new ListAppender<ILoggingEvent>();
    logs.start();
    logger.addAppender(logs);
    try {
      var result = mvc.perform(get("/service/failed"))
          .andExpect(status().isServiceUnavailable())
          .andExpect(jsonPath("$.code").value("EXTERNAL_SERVICE_UNAVAILABLE"))
          .andExpect(header().doesNotExist("Retry-After"))
          .andReturn();
      var exception = result.getResolvedException();
      assertThat(exception).isSameAs(ProbeController.FAILURE);
      assertThat(exception.getCause()).isSameAs(ProbeController.CAUSE);
      assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-key", "37.123", "secret-place");
      for (String name : result.getResponse().getHeaderNames()) {
        assertThat(result.getResponse().getHeaders(name).toString()).doesNotContain("secret-key", "37.123", "secret-place");
      }
      assertThat(logs.list).isEmpty();
    } finally {
      logger.detachAppender(logs);
      logs.stop();
    }
  }

  @Test
  @DisplayName("#573-S4 [경계] 무효 대기 시간과 올림 오버플로는 거부하고 최대 정수 초는 손실 없이 보낸다")
  void durationBoundaries() {
    for (Duration invalid : new Duration[] {null, Duration.ZERO, Duration.ofNanos(-1), Duration.ofSeconds(Long.MAX_VALUE, 1)}) {
      assertThatThrownBy(() -> new Limited(invalid)).isInstanceOf(IllegalArgumentException.class);
    }
    Duration maximum = Duration.ofSeconds(Long.MAX_VALUE);
    var exception = new Limited(maximum);
    assertThat(exception.getRetryAfter()).isEqualTo(maximum);
    assertThat(new GlobalExceptionHandler().handle(exception).getHeaders().getFirst("Retry-After"))
        .isEqualTo(Long.toString(Long.MAX_VALUE));
  }

  private static class Limited extends RequestLimitExceededException {
    Limited(Duration duration) { super(duration); }
  }

  @RestController
  static class ProbeController {
    static final Throwable CAUSE = new RuleViolationException(PRIVATE) {};
    static final ExternalServiceUnavailableException FAILURE = new ExternalServiceUnavailableException(PRIVATE, CAUSE) {};
    @GetMapping("/service/limited")
    void limited(@RequestParam long nanos) { throw new Limited(Duration.ofNanos(nanos)); }
    @GetMapping("/service/unconfigured")
    void unconfigured() { throw new ExternalServiceUnavailableException("provider key missing") {}; }
    @GetMapping("/service/failed")
    void failed() { throw FAILURE; }
  }
}
