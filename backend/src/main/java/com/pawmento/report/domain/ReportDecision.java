package com.pawmento.report.domain;

import com.pawmento.report.domain.exception.InvalidReportException;

// 관리자의 처리·기각 결정과 메모 (#92-R3). 메모는 신고 설명과 같은 TextTrim 기준으로 앞뒤 공백을 지운 뒤 1~500자다
public record ReportDecision(Resolution resolution, String note) {

	public static final int NOTE_MAX_LENGTH = 500;

	public enum Resolution {
		RESOLVED, DISMISSED
	}

	public static ReportDecision of(String resolution, String note) {
		return new ReportDecision(parse(resolution), normalizeNote(note));
	}

	private static Resolution parse(String value) {
		if ("RESOLVED".equals(value)) {
			return Resolution.RESOLVED;
		}
		if ("DISMISSED".equals(value)) {
			return Resolution.DISMISSED;
		}
		throw new InvalidReportException("resolution은 RESOLVED 또는 DISMISSED여야 해요.");
	}

	private static String normalizeNote(String note) {
		String stripped = note == null ? "" : TextTrim.strip(note);
		if (stripped.isEmpty() || stripped.length() > NOTE_MAX_LENGTH) {
			throw new InvalidReportException("처리 메모는 1~" + NOTE_MAX_LENGTH + "자로 입력해 주세요.");
		}
		// 신고 설명(Report)과 같은 이유로 NUL과 짝이 없는 서로게이트를 거절한다. 신고 접수 파일을 고치지 않도록 같은 검사를 둔다
		if (stripped.indexOf('\u0000') >= 0 || hasUnpairedSurrogate(stripped)) {
			throw new InvalidReportException("메모에 쓸 수 없는 문자가 있어요.");
		}
		return stripped;
	}

	private static boolean hasUnpairedSurrogate(String value) {
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			if (Character.isHighSurrogate(c) && i + 1 < value.length()
					&& Character.isLowSurrogate(value.charAt(i + 1))) {
				i++;
			}
			else if (Character.isSurrogate(c)) {
				return true;
			}
		}
		return false;
	}
}
