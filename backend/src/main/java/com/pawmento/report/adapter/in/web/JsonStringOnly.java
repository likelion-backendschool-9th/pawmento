package com.pawmento.report.adapter.in.web;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

// JSON 문자열만 받는다. Jackson은 기본으로 숫자·불리언을 문자열로 바꿔 주는데, 그러면 123 같은 값이 설명 검사를 통과한다.
// 다른 토큰이면 요청을 읽지 못한 것으로 보고 400 VALIDATION이 된다. JSON null은 여기까지 오지 않고 null이 된다
class JsonStringOnly extends ValueDeserializer<String> {

	@Override
	public String deserialize(JsonParser parser, DeserializationContext context) {
		if (parser.currentToken() == JsonToken.VALUE_STRING) {
			return parser.getString();
		}
		return (String) context.handleUnexpectedToken(String.class, parser);
	}

}
