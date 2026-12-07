package com.pawmento.global.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.pawmento.global.web.RawQuery.Problem;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 공통 쿼리 파서가 넘기는 실패 원인과 키를 직접 본다. 다이어리는 원인을 한 예외로 합쳐 이 매핑이 틀려도 드러나지 않는다 (#676)
class RawQueryTest {
  private static final Set<String> ACCEPTED = Set.of("a", "b");

  // 실패하면 원인과 키를 담아 던진다
  private record Failure(String key, Problem problem) {}

  private static final class Failed extends RuntimeException {
    private final Failure failure;

    Failed(String key, Problem problem) {
      this.failure = new Failure(key, problem);
    }
  }

  private static Map<String, String> parse(String query) {
    return RawQuery.parse(query, ACCEPTED, Failed::new);
  }

  private static Failure failure(String query) {
    Throwable thrown = catchThrowable(() -> parse(query));
    assertThat(thrown).as("query=%s", query).isInstanceOf(Failed.class);
    return ((Failed) thrown).failure;
  }

  @Test
  @DisplayName("#73-S7 [경계] 공통 파서는 받는 키를 쌍마다 값 디코딩 → 빈 값 → 중복 순서로 보고 처음 실패한 키와 원인을 넘기며, 디코딩할 수 없는 키와 받지 않는 키는 값이 깨져도 지나간다")
  void reportsFirstFailureAndSkipsUnusedKeys() {
    assertThat(parse(null)).as("null").isEmpty();
    assertThat(parse("")).as("빈 쿼리").isEmpty();
    assertThat(parse("%61=1&b=%EC%A0%95+%ED%99%94&x=%zz&%zz=1&y="))
        .as("인코딩한 키·값과 + 공백, 깨진 받지 않는 키와 값은 지나감")
        .isEqualTo(Map.of("a", "1", "b", "정 화"));

    var cases =
        Map.of(
            "a=%zz", new Failure("a", Problem.MALFORMED_ENCODING),
            "a=%C3%28", new Failure("a", Problem.MALFORMED_ENCODING),
            "a=%zz&a=", new Failure("a", Problem.MALFORMED_ENCODING),
            "a", new Failure("a", Problem.EMPTY_VALUE),
            "b=1&a=", new Failure("a", Problem.EMPTY_VALUE),
            "a=1&%61=2", new Failure("a", Problem.DUPLICATED_KEY),
            "b=1&a=1&b=%zz", new Failure("b", Problem.MALFORMED_ENCODING));
    cases.forEach((query, expected) -> assertThat(failure(query)).as("query=%s", query).isEqualTo(expected));
  }
}
