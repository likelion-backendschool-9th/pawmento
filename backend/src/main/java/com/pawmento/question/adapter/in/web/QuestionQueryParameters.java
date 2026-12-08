package com.pawmento.question.adapter.in.web;

import com.pawmento.global.web.RawQuery;
import com.pawmento.question.adapter.in.web.exception.InvalidQuestionRequestException;
import com.pawmento.question.application.port.in.GetQuestionPromptQuery;
import com.pawmento.question.application.port.in.ListAdminQuestionsQuery;
import com.pawmento.question.application.port.in.ListQuestionAnswersQuery;
import com.pawmento.question.application.port.in.ListQuestionPromptsQuery;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;

final class QuestionQueryParameters {
  private final Map<String, String> values;

  QuestionQueryParameters(String raw, String... allowedKeys) {
    this(RawQuery.parse(raw, Set.of(allowedKeys), (key, problem) -> new InvalidQuestionRequestException()));
  }

  private QuestionQueryParameters(Map<String, String> values) {
    this.values = values;
  }

  static Long petId(String raw) {
    return new QuestionQueryParameters(raw, "petId").petId();
  }

  static ListAdminQuestionsQuery admin(Long member, String raw) {
    var values = RawQuery.parse(raw, Set.of("mode", "enabled", "q", "page", "size"),
        Set.of("q"), (key, problem) -> new InvalidQuestionRequestException());
    return new QuestionQueryParameters(values).admin(member);
  }

  private ListAdminQuestionsQuery admin(Long member) {
    String mode = values.get("mode"), enabled = values.get("enabled");
    if (mode != null && !Set.of("ACTIVE", "GARDEN").contains(mode))
      throw new InvalidQuestionRequestException();
    if (enabled != null && !Set.of("true", "false").contains(enabled))
      throw new InvalidQuestionRequestException();
    String search = values.get("q");
    if (search != null) {
      search = search.strip();
      if (search.length() > 300 || search.indexOf('\0') >= 0)
        throw new InvalidQuestionRequestException();
    }
    return ListAdminQuestionsQuery.from(member, mode,
        enabled == null ? null : Boolean.valueOf(enabled), search,
        integer("page", 0, 0, Integer.MAX_VALUE),
        integer("size", 20, 1, 100));
  }

  Long petId() {
    return number("petId", true, 1);
  }

  long version() {
    return number("version", true, 0);
  }

  ListQuestionAnswersQuery list(Long member) {
    String mode = values.get("mode");
    if (mode != null && !Set.of("ACTIVE", "GARDEN").contains(mode))
      throw new InvalidQuestionRequestException();
    return ListQuestionAnswersQuery.from(
        member,
        petId(),
        mode,
        number("promptId", false, 1),
        number("authorMemberId", false, 1),
        date("from"),
        date("to"),
        integer("page", 0, 0, Integer.MAX_VALUE),
        integer("size", 20, 1, 100));
  }

  static ListQuestionPromptsQuery prompts(Long member, String raw) {
    var values = RawQuery.parse(raw, Set.of("petId", "mode", "page", "size"),
        Set.of("mode"), (key, problem) -> new InvalidQuestionRequestException());
    return new QuestionQueryParameters(values).prompts(member);
  }

  private ListQuestionPromptsQuery prompts(Long member) {
    return ListQuestionPromptsQuery.from(
        member,
        petId(),
        values.get("mode"),
        integer("page", 0, 0, Integer.MAX_VALUE),
        integer("size", 20, 1, 100));
  }

  GetQuestionPromptQuery prompt(Long member, String promptId) {
    return new GetQuestionPromptQuery(
        member,
        petId(),
        decimal(promptId, 1),
        integer("page", 0, 0, Integer.MAX_VALUE),
        integer("size", 20, 1, 100));
  }

  private int integer(String key, int defaultValue, int min, int max) {
    Long n = number(key, false, min);
    if (n == null) return defaultValue;
    if (n > max) throw new InvalidQuestionRequestException();
    return n.intValue();
  }

  private Long number(String key, boolean required, long min) {
    String value = values.get(key);
    if (value == null && !required) return null;
    return decimal(value, min);
  }

  private static Long decimal(String value, long min) {
    if (value == null || !value.matches("[0-9]+")) throw new InvalidQuestionRequestException();
    try {
      long n = Long.parseLong(value);
      if (n < min) throw new InvalidQuestionRequestException();
      return n;
    } catch (NumberFormatException e) {
      throw new InvalidQuestionRequestException();
    }
  }

  private LocalDate date(String key) {
    String value = values.get(key);
    if (value == null) return null;
    if (!value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new InvalidQuestionRequestException();
    try {
      return LocalDate.parse(value);
    } catch (java.time.DateTimeException e) {
      throw new InvalidQuestionRequestException();
    }
  }
}
