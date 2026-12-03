package com.pawmento.report.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.report.domain.exception.InvalidReportException;

class TextTrimTest {

	@Test
	@DisplayName("#112-S9 JavaScript trim()과 같은 문자를 지우고, 비어 있는 기타 설명은 거절한다")
	void trimsWhitespaceAndRejectsBlankOtherDetail() {
		var post = new ReportTarget(TargetType.POST, 7L, 2L, 2L, "산책 후기", "공원 한 바퀴", "LIFE", List.of());
		for (String space : new String[] {" ", "\t", "\n", "\u000B", "\u000C", "\r", "\u00A0", "\u3000", "\u2028",
			"\u2029", "\uFEFF"}) {
			assertThat(TextTrim.strip(space + "글" + space))
				.as("U+%04X", (int)space.charAt(0))
				.isEqualTo("글");
			assertThatThrownBy(() -> Report.receive(post, 1L, "OTHER", space))
				.as("설명이 U+%04X뿐일 때", (int)space.charAt(0))
				.isInstanceOf(InvalidReportException.class);
		}

		for (char c = '\u001C'; c <= '\u001F'; c++) {
			String value = c + "글" + c;
			assertThat(TextTrim.strip(value))
				.as("U+%04X", (int)c)
				.isEqualTo(value);
		}

		for (String detail : new String[] {null, "", "   ", "\n\t", " \u3000"}) {
			assertThatThrownBy(() -> Report.receive(post, 1L, "OTHER", detail))
				.as("설명 %s", detail == null ? "null" : detail.codePoints().boxed().toList())
				.isInstanceOf(InvalidReportException.class);
		}
	}
}
