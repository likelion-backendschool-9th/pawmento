package com.pawmento.member.adapter.in.web;

// 연결 시작 응답. 화면은 이 state를 제공자 인가 주소에 싣는다. 브라우저 확인값은 쿠키로만 준다 (#109-R4)
record SocialLinkStateResponse(String state) {
}
