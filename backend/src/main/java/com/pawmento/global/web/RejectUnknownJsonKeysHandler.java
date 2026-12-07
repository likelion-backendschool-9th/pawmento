package com.pawmento.global.web;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.deser.DeserializationProblemHandler;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

/**
 * {@link RejectUnknownJsonKeys}가 붙은 타입에 모르는 키가 오면 오류를 던진다. 표시가 없는 타입은 Jackson 기본대로 무시한다.
 * 던진 오류는 HttpMessageNotReadableException이 되어 전역 처리기가 400 VALIDATION으로 응답한다 (#675).
 */
public class RejectUnknownJsonKeysHandler extends DeserializationProblemHandler {

  @Override
  public boolean handleUnknownProperty(
      DeserializationContext ctxt,
      JsonParser p,
      ValueDeserializer<?> deserializer,
      Object beanOrClass,
      String propertyName) {
    // record처럼 생성자로 만드는 타입은 아직 객체가 없어 Class가 온다
    Class<?> type = beanOrClass instanceof Class<?> c ? c : beanOrClass.getClass();
    if (!type.isAnnotationPresent(RejectUnknownJsonKeys.class)) return false;
    throw UnrecognizedPropertyException.from(
        p, beanOrClass, propertyName, deserializer.getKnownPropertyNames());
  }
}
