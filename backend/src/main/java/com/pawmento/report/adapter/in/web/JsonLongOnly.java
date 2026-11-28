package com.pawmento.report.adapter.in.web;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

// JSON 정수만 받는다. Jackson은 기본으로 문자열 "7"을 숫자로 바꿔 주는데, 대상 id는 숫자로만 받는다.
// 다른 토큰이면 요청을 읽지 못한 것으로 보고 400 VALIDATION이 된다. JSON null은 여기까지 오지 않고 null이 된다
class JsonLongOnly extends ValueDeserializer<Long> {

	@Override
	public Long deserialize(JsonParser parser, DeserializationContext context) {
		if (parser.currentToken() == JsonToken.VALUE_NUMBER_INT) {
			return parser.getLongValue();
		}
		return (Long) context.handleUnexpectedToken(Long.class, parser);
	}

}
