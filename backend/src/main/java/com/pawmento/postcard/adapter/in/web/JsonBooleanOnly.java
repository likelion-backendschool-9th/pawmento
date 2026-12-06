package com.pawmento.postcard.adapter.in.web;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

// Jackson이 문자열 "true"나 숫자 1을 true로 바꿔 주므로 연령 확인은 JSON 불리언으로만 받는다.
// 다른 토큰은 본문 읽기 오류로 처리한다. JSON null은 필수 값 검증에서 거절한다.
class JsonBooleanOnly extends ValueDeserializer<Boolean> {
  @Override
  public Boolean deserialize(JsonParser parser, DeserializationContext context) {
    JsonToken token = parser.currentToken();
    if (token == JsonToken.VALUE_TRUE) {
      return true;
    }
    if (token == JsonToken.VALUE_FALSE) {
      return false;
    }
    return (Boolean) context.handleUnexpectedToken(Boolean.class, parser);
  }
}
