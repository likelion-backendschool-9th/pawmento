package com.pawmento.member.adapter.in.web;

// 이메일 형식의 추가 기준. @Email은 국제 표준이라 ss@q처럼 점이 없는 도메인도 통과시키므로,
// 아이디@도메인.최상위도메인만 받는다. 최상위 도메인은 글자로 시작하는 2자 이상(.com, .한국, 결합 문자가 있는 .भारत)이거나
// 국제화 도메인의 영문 표기(.xn--3e0b707e, 대소문자 무관)다. 프론트 isEmailAddress와 같은 기준이다 (12/9 QA, #1050 리뷰)
final class EmailFormat {

	static final String PATTERN = "^[^@\\s]+@[^@\\s]+\\.(?:\\p{L}[\\p{L}\\p{M}]+|[Xx][Nn]--[A-Za-z0-9-]+)$";

	private EmailFormat() {
	}

}
