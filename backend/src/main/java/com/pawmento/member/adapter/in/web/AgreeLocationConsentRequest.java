package com.pawmento.member.adapter.in.web;

// 위치정보 동의 시트가 보내는 본문. 화면이 본 위치정보 이용약관 버전이다 (#506-S14)
record AgreeLocationConsentRequest(Integer version) {
}
