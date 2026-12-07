package com.pawmento.diary.adapter.in.web;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.global.exception.RuleViolationException;
import com.pawmento.global.web.RejectUnknownJsonKeysHandler;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

// 위치 객체를 웹 요청과 같은 순서로 읽는다: Jackson(StrictJson) → Bean Validation → DiaryLocationChange (#675에서 DiaryLocationRequestValuesTest를 옮김)
class DiaryLocationRequestTest {
  // 웹과 같이 모르는 키 거절 처리기를 단다(global.web.JsonConfig)
  private final JsonMapper mapper =
      JsonMapper.builder().addHandler(new RejectUnknownJsonKeysHandler()).build();
  private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

  private DiaryLocationChange parse(String json) {
    var request =
        mapper.readValue(
            "{\"recordedDate\":\"2026-11-17\",\"location\":" + json + "}",
            CreateDiaryEntryRequest.class);
    var violations = validator.validate(request);
    if (!violations.isEmpty()) throw new RejectedException(violations.toString());
    return request.features().location();
  }

  // 웹에서는 Jackson 오류와 검증 실패가 모두 400 VALIDATION이다
  private void assertRejected(String json) {
    assertThatThrownBy(() -> parse(json))
        .as(json)
        .isInstanceOfAny(JacksonException.class, RejectedException.class, RuleViolationException.class);
  }

  private static final class RejectedException extends RuntimeException {
    RejectedException(String message) {
      super(message);
    }
  }

  @Test
  @DisplayName("#44-S2 잘못된 위치 JSON·누락 좌표·문자열 숫자·범위 초과를 저장 전에 거부한다")
  void invalidInput() {
    for (String json :
        new String[] {
          "null",
          "[]",
          "{}",
          "{\"mode\":null}",
          "{\"mode\":\"OTHER\"}",
          "{\"mode\":\"MANUAL\"}",
          "{\"mode\":\"MANUAL\",\"latitude\":null,\"longitude\":127}",
          "{\"mode\":\"MANUAL\",\"latitude\":\"37\",\"longitude\":127}",
          "{\"mode\":\"MANUAL\",\"latitude\":true,\"longitude\":127}",
          "{\"mode\":\"MANUAL\",\"latitude\":91,\"longitude\":127}",
          "{\"mode\":\"MANUAL\",\"latitude\":0,\"longitude\":181}",
          "{\"mode\":\"MANUAL\",\"latitude\":0,\"longitude\":1e309}",
          "{\"mode\":\"MANUAL\",\"latitude\":0,\"longitude\":127,\"placeName\":3}",
          "{\"mode\":\"KEEP\"}"
        }) {
      assertRejected(json);
    }
  }

  @Test
  @DisplayName("#44-S4 위치 객체의 서버 소유·알 수 없는 필드와 NONE/AUTO의 수동 위치 값 주입을 거부한다")
  void rejectsInjectedFields() {
    for (String field :
        new String[] {"revision", "source", "sourceAssetId", "createdBy", "extra"}) {
      String json = "{\"mode\":\"MANUAL\",\"latitude\":37,\"longitude\":127,\"" + field + "\":1}";
      assertRejected(json);
    }
    // 모르는 키를 모으던 구성요소 이름(unknownKeys)으로 보내도 거절한다
    for (String value : new String[] {"{\"y\":1}", "null", "{}"}) {
      assertRejected("{\"mode\":\"AUTO\",\"unknownKeys\":" + value + "}");
    }
    for (String mode : new String[] {"NONE", "AUTO"}) {
      for (String field : new String[] {"\"latitude\":0", "\"longitude\":0", "\"placeName\":\" \""}) {
        String json = "{\"mode\":\"" + mode + "\"," + field + "}";
        assertRejected(json);
      }
    }
  }

  @Test
  @DisplayName("#44-S7 장소명 null·공백은 이름 없음이고 사용자 255자 초과는 입력 오류다")
  void nameBoundary() {
    for (String suffix : new String[] {"", ",\"placeName\":null", ",\"placeName\":\" \""}) {
      assertThat(
              parse("{\"mode\":\"MANUAL\",\"latitude\":0,\"longitude\":0" + suffix + "}")
                  .intent()
                  .placeName())
          .isNull();
    }
    assertThatThrownBy(
            () ->
                parse(
                    "{\"mode\":\"MANUAL\",\"latitude\":0,\"longitude\":0,\"placeName\":\""
                        + "가".repeat(256)
                        + "\"}"))
        .isInstanceOf(RuleViolationException.class);
  }
}
