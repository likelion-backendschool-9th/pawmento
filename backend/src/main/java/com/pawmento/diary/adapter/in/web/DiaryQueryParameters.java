package com.pawmento.diary.adapter.in.web;

import com.pawmento.diary.adapter.in.web.exception.InvalidDiaryRequestException;
import com.pawmento.global.web.RawQuery;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Map;
import java.util.Set;

// Servlet parameter/DTO 바인딩 전에 원본 쿼리의 중복·빈 값·인코딩을 검사한다. 쌍 나누기·디코딩·중복은 global.web.RawQuery가 한다 (#676)
final class DiaryQueryParameters {
  private final Map<String, String> values;

  private DiaryQueryParameters(Map<String, String> values) {
    this.values = Map.copyOf(values);
  }

  static DiaryQueryParameters parse(String query, String... accepted) {
    // 원인과 상관없이 같은 400이다
    return new DiaryQueryParameters(
        RawQuery.parse(query, Set.of(accepted), (key, problem) -> new InvalidDiaryRequestException()));
  }

  String optional(String key) {
    return values.get(key);
  }

  String required(String key) {
    var value = optional(key);
    if (value == null) throw new InvalidDiaryRequestException();
    return value;
  }

  long petId() {
    return number("petId", 1);
  }

  long version() {
    return number("version", 0);
  }

  // 선택 id. 없으면 null이고, 있으면 1 이상의 숫자여야 한다
  Long optionalId(String key) {
    if (optional(key) == null) return null;
    return number(key, 1);
  }

  int integer(String key, int fallback) {
    if (optional(key) == null) return fallback;
    long value = number(key, 0);
    if (value > Integer.MAX_VALUE) throw new InvalidDiaryRequestException();
    return (int) value;
  }

  LocalDate date(String key) {
    String value = optional(key);
    if (value == null) return null;
    try {
      if (!value.matches("\\d{4}-\\d{2}-\\d{2}")) throw new DateTimeException("date");
      return LocalDate.parse(value);
    } catch (DateTimeException e) {
      throw new InvalidDiaryRequestException();
    }
  }

  YearMonth month() {
    String value = required("month");
    try {
      if (!value.matches("\\d{4}-\\d{2}")) throw new DateTimeException("month");
      return YearMonth.parse(value);
    } catch (DateTimeException e) {
      throw new InvalidDiaryRequestException();
    }
  }

  private long number(String key, long minimum) {
    String value = required(key);
    try {
      if (!value.matches("[0-9]+")) throw new NumberFormatException();
      long result = Long.parseLong(value);
      if (result < minimum) throw new NumberFormatException();
      return result;
    } catch (NumberFormatException e) {
      throw new InvalidDiaryRequestException();
    }
  }
}
