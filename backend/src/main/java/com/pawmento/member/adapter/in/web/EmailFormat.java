package com.pawmento.member.adapter.in.web;

// 이메일 형식의 추가 기준. @Email은 국제 표준이라 ss@q처럼 점이 없는 도메인도 통과시키므로,
// 아이디@도메인.최상위도메인(영문 2자 이상)만 받는다. 프론트 isEmailAddress와 같은 기준이다 (12/9 QA)
final class EmailFormat {

	static final String PATTERN = "^[^@\\s]+@[^@\\s]+\\.[A-Za-z]{2,}$";

	private EmailFormat() {
	}

}
