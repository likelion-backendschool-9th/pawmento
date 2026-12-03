package com.pawmento.member.adapter.in.web;

import java.util.Set;

// 동의 화면이 보내는 본문. 항목은 문자열로 받고 서비스가 해석한다(웹은 도메인을 보지 않는다, #52-S9) (#506-S9)
record AgreeConsentRequest(Integer version, Set<String> agreed) {
}
