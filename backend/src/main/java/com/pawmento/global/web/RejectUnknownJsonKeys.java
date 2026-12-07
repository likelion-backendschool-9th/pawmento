package com.pawmento.global.web;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 받지 않는 키가 하나라도 오면 요청 본문을 400 VALIDATION으로 거절할 Request record에 붙인다 (#675).
 *
 * <p>Jackson 3은 모르는 키를 기본으로 무시한다. 이 표시가 붙은 타입에서만 {@link RejectUnknownJsonKeysHandler}가 모르는
 * 키를 오류로 바꾼다. record 구성요소에 모르는 키를 모으는 {@code @JsonAnySetter}를 두지 않는다. 그 구성요소 이름을 JSON 키로
 * 보내면 Jackson이 그 키를 구성요소 값으로 받아 거절을 피하기 때문이다.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
public @interface RejectUnknownJsonKeys {}
