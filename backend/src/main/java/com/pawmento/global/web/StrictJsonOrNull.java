package com.pawmento.global.web;

import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.util.AccessPattern;

// StrictJson과 같지만 명시적 null을 받는다. null이 "값 없음"이라는 뜻인 필드(예: 다이어리 장소명)에만 붙인다 (#675)
public class StrictJsonOrNull extends StrictJson {

  public StrictJsonOrNull() {
  }

  private StrictJsonOrNull(JavaType type, ValueDeserializer<Object> objects) {
    super(type, objects);
  }

  @Override
  protected StrictJson copy(JavaType type, ValueDeserializer<Object> objects) {
    return new StrictJsonOrNull(type, objects);
  }

  @Override
  public Object getNullValue(DeserializationContext ctxt) {
    return null;
  }

  @Override
  public AccessPattern getNullAccessPattern() {
    return AccessPattern.CONSTANT;
  }
}
