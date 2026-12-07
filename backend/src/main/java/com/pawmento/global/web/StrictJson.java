package com.pawmento.global.web;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.BeanProperty;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.util.AccessPattern;

/**
 * 요청 본문 필드를 JSON에 온 타입 그대로만 받는다. {@code @JsonDeserialize(using = StrictJson.class)}로 필드에 붙인다 (#675).
 *
 * <ul>
 *   <li>Jackson 기본 변환을 하지 않는다. 숫자 자리의 문자열("5"), 정수 자리의 소수(5.0·0.5), 불리언 자리의 숫자, Long 범위를
 *       넘는 정수, 유한하지 않은 실수(1e309)는 거절한다.
 *   <li>명시적 null은 거절하고, 필드를 생략하면 null로 둔다. 그래서 수정 요청의 "생략하면 그대로, null이면 400"을 지킨다.
 *       Jackson은 JSON null이면 getNullValue를, 생략이면 getAbsentValue를 부른다.
 *   <li>받는 타입: String, Long, Integer, Double, Boolean, LocalDate(yyyy-MM-dd이고 실제 있는 날짜), 이 타입들의 List,
 *       객체(record). 객체는 JSON 객체인지만 보고 기본 역직렬화에 맡긴다.
 * </ul>
 *
 * 거절하면 HttpMessageNotReadableException이 되어 전역 처리기가 400 VALIDATION("요청 형식이 올바르지 않습니다.")으로 응답한다.
 */
public class StrictJson extends ValueDeserializer<Object> {

  private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");

  private final JavaType type;

  private final ValueDeserializer<Object> objects;

  public StrictJson() {
    this(null, null);
  }

  protected StrictJson(JavaType type, ValueDeserializer<Object> objects) {
    this.type = type;
    this.objects = objects;
  }

  @Override
  public ValueDeserializer<?> createContextual(DeserializationContext ctxt, BeanProperty property) {
    JavaType target = property.getType();
    boolean plain = scalar(target.getRawClass()) || List.class.isAssignableFrom(target.getRawClass());
    return copy(target, plain ? null : ctxt.findContextualValueDeserializer(target, property));
  }

  protected StrictJson copy(JavaType type, ValueDeserializer<Object> objects) {
    return new StrictJson(type, objects);
  }

  @Override
  public Object deserialize(JsonParser p, DeserializationContext ctxt) {
    Class<?> raw = type.getRawClass();
    if (List.class.isAssignableFrom(raw)) {
      if (!p.hasToken(JsonToken.START_ARRAY)) {
        return reject(ctxt);
      }
      Class<?> element = type.getContentType().getRawClass();
      List<Object> values = new ArrayList<>();
      while (p.nextToken() != JsonToken.END_ARRAY) {
        values.add(scalarValue(p, ctxt, element));
      }
      return values;
    }
    if (scalar(raw)) {
      return scalarValue(p, ctxt, raw);
    }
    if (!p.hasToken(JsonToken.START_OBJECT)) {
      return reject(ctxt);
    }
    return objects.deserialize(p, ctxt);
  }

  // 명시적 null. 매번 불러야 거절이 적용된다
  @Override
  public Object getNullValue(DeserializationContext ctxt) {
    return reject(ctxt);
  }

  @Override
  public AccessPattern getNullAccessPattern() {
    return AccessPattern.DYNAMIC;
  }

  // 생략은 받지 않음(null)이다
  @Override
  public Object getAbsentValue(DeserializationContext ctxt) {
    return null;
  }

  protected Object reject(DeserializationContext ctxt) {
    return ctxt.reportInputMismatch(type, "요청 형식이 올바르지 않습니다.");
  }

  private Object scalarValue(JsonParser p, DeserializationContext ctxt, Class<?> raw) {
    if (raw == String.class && p.hasToken(JsonToken.VALUE_STRING)) {
      return p.getString();
    }
    if ((raw == Long.class || raw == Integer.class) && p.hasToken(JsonToken.VALUE_NUMBER_INT)) {
      var number = p.getNumberType();
      if (number == JsonParser.NumberType.INT || number == JsonParser.NumberType.LONG) {
        long value = p.getLongValue();
        if (raw == Long.class) {
          return value;
        }
        if (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
          return (int) value;
        }
      }
      return reject(ctxt);
    }
    if (raw == Double.class
        && (p.hasToken(JsonToken.VALUE_NUMBER_INT) || p.hasToken(JsonToken.VALUE_NUMBER_FLOAT))) {
      double value = p.getDoubleValue();
      return Double.isFinite(value) ? value : reject(ctxt);
    }
    if (raw == Boolean.class && (p.hasToken(JsonToken.VALUE_TRUE) || p.hasToken(JsonToken.VALUE_FALSE))) {
      return p.hasToken(JsonToken.VALUE_TRUE);
    }
    if (raw == LocalDate.class && p.hasToken(JsonToken.VALUE_STRING) && DATE.matcher(p.getString()).matches()) {
      try {
        return LocalDate.parse(p.getString());
      }
      catch (DateTimeException e) {
        return reject(ctxt);
      }
    }
    return reject(ctxt);
  }

  private static boolean scalar(Class<?> raw) {
    return raw == String.class || raw == Long.class || raw == Integer.class || raw == Double.class
        || raw == Boolean.class || raw == LocalDate.class;
  }
}
