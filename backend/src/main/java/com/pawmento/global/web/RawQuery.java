package com.pawmento.global.web;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * 원본 쿼리 문자열(디코딩 전)에서 API가 받는 키의 값을 엄격하게 읽는다 (#141, #676).
 *
 * <ul>
 *   <li>{@code &}로 쌍을 나누고 첫 {@code =}로 키와 값을 나눈다. 퍼센트 인코딩은 한 번만 풀고 {@code +}는 공백으로 본다.
 *   <li>디코딩할 수 없는 키와 받지 않는 키는 값과 인코딩을 보지 않고 지나간다.
 *   <li>받는 키는 쌍마다 값 디코딩(잘못된 %XX·깨진 UTF-8) → 빈 값({@code key}·{@code key=}) → 중복(인코딩한 같은 키 포함)
 *       순서로 보고, 처음 만난 실패의 키와 원인으로 호출자가 만든 예외를 던진다.
 * </ul>
 *
 * 어떤 예외와 문구로 응답할지는 각 도메인이 정한다. 날짜·숫자 같은 값의 형식도 각 도메인이 본다.
 * 쓰는 조건은 docs/backend-architecture.md의 "쿼리 문자열을 직접 읽는 조건"을 따른다.
 */
public final class RawQuery {

  /** 받는 키의 값을 읽지 못한 원인 */
  public enum Problem {
    MALFORMED_ENCODING,
    EMPTY_VALUE,
    DUPLICATED_KEY
  }

  private RawQuery() {}

  /**
   * @param rawQuery 디코딩하기 전의 쿼리 문자열(없으면 null)
   * @param accepted 이 API가 받는 키
   * @param failure 실패한 키와 원인으로 던질 예외를 만든다
   * @return 받는 키 중 온 것만 담은 바꿀 수 없는 Map
   */
  public static Map<String, String> parse(
      String rawQuery,
      Set<String> accepted,
      BiFunction<String, Problem, ? extends RuntimeException> failure) {
    return parse(rawQuery, accepted, Set.of(), failure);
  }

  /** Allows an explicit empty value (key=) only for the selected keys. A bare key still fails. */
  public static Map<String, String> parse(
      String rawQuery,
      Set<String> accepted,
      Set<String> allowEmpty,
      BiFunction<String, Problem, ? extends RuntimeException> failure) {
    Map<String, String> values = new HashMap<>();
    if (rawQuery == null || rawQuery.isEmpty()) return Map.of();
    for (String pair : rawQuery.split("&", -1)) {
      String[] parts = pair.split("=", 2);
      String key = decode(parts[0]);
      if (key == null || !accepted.contains(key)) continue;
      String value = parts.length == 2 ? decode(parts[1]) : "";
      if (value == null) throw failure.apply(key, Problem.MALFORMED_ENCODING);
      if (value.isEmpty() && (parts.length != 2 || !allowEmpty.contains(key))) throw failure.apply(key, Problem.EMPTY_VALUE);
      if (values.putIfAbsent(key, value) != null) throw failure.apply(key, Problem.DUPLICATED_KEY);
    }
    return Map.copyOf(values);
  }

  // 잘못된 %XX나 UTF-8이 아닌 바이트면 null
  private static String decode(String raw) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    byte[] input = raw.getBytes(StandardCharsets.UTF_8);
    for (int i = 0; i < input.length; i++) {
      if (input[i] == '%') {
        if (i + 2 >= input.length) return null;
        int high = Character.digit((char) input[++i], 16);
        int low = Character.digit((char) input[++i], 16);
        if (high < 0 || low < 0) return null;
        bytes.write(high * 16 + low);
      } else {
        bytes.write(input[i] == '+' ? ' ' : input[i]);
      }
    }
    try {
      return StandardCharsets.UTF_8
          .newDecoder()
          .onMalformedInput(CodingErrorAction.REPORT)
          .onUnmappableCharacter(CodingErrorAction.REPORT)
          .decode(ByteBuffer.wrap(bytes.toByteArray()))
          .toString();
    } catch (CharacterCodingException e) {
      return null;
    }
  }
}
