package com.pawmento.inquiry.domain;

// 제목·내용·답변의 앞뒤 공백을 지우고 코드 포인트로 길이를 센다 (#956-R1·R4).
// 앞뒤 공백 기준은 프론트엔드의 trim()이다(report의 TextTrim과 같은 문자 집합)
public final class InquiryText {
	public static final int TITLE_MAX = 100;
	public static final int CONTENT_MAX = 2000;
	public static final int ANSWER_MAX = 2000;
	static final String INVALID_CHARACTER = "쓸 수 없는 문자가 있어요.";

	private InquiryText() {
	}

	public static String title(String raw) {
		return check(raw, TITLE_MAX, "제목은 1~100자로 입력해 주세요.");
	}

	public static String content(String raw) {
		return check(raw, CONTENT_MAX, "내용은 1~2,000자로 입력해 주세요.");
	}

	// 위치 철회 문의의 내용은 0~2,000자다. 비우면 빈 문자열로 저장한다 (#956-R6)
	public static String optionalContent(String raw) {
		if (raw == null) return "";
		String value = strip(raw);
		if (value.isEmpty()) return value;
		return check(value, CONTENT_MAX, "내용은 2,000자까지 입력해 주세요.");
	}

	public static String answer(String raw) {
		return check(raw, ANSWER_MAX, "답변은 1~2,000자로 입력해 주세요.");
	}

	private static String check(String raw, int max, String message) {
		if (raw == null) throw new InvalidInquiryException(message);
		String value = strip(raw);
		int length = value.codePointCount(0, value.length());
		if (length < 1 || length > max) throw new InvalidInquiryException(message);
		// PostgreSQL 문자열에 넣을 수 없는 NUL과 짝이 없는 서로게이트는 500 대신 400으로 거절한다
		if (value.indexOf('\0') >= 0 || hasUnpairedSurrogate(value))
			throw new InvalidInquiryException(INVALID_CHARACTER);
		return value;
	}

	static String strip(String value) {
		int start = 0;
		int end = value.length();
		while (start < end && isSpace(value.charAt(start))) start++;
		while (end > start && isSpace(value.charAt(end - 1))) end--;
		return value.substring(start, end);
	}

	// JavaScript trim()이 지우는 문자: 탭·줄바꿈·U+000B~U+000D, BOM, 공백 범주(Zs)와 줄·문단 구분자
	private static boolean isSpace(char c) {
		return (c >= '\t' && c <= '\r') || c == '﻿' || Character.isSpaceChar(c);
	}

	private static boolean hasUnpairedSurrogate(String value) {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (Character.isHighSurrogate(c)) {
				if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(i + 1))) return true;
				i++;
			} else if (Character.isLowSurrogate(c)) {
				return true;
			}
		}
		return false;
	}
}
