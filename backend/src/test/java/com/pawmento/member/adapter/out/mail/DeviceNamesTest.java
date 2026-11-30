package com.pawmento.member.adapter.out.mail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.DisplayName;

class DeviceNamesTest {

	// 다른 브라우저 이름이 함께 들어 있는 실제 원문들이다. 순서를 바꾸면 Chrome이 Safari로, Edge가 Chrome으로, iPhone이 Mac으로 읽힌다
	@ParameterizedTest(name = "{1}")
	@CsvSource(delimiter = '|', value = {
		"Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 | Mac의 Chrome",
		"Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.1 Safari/605.1.15 | Mac의 Safari",
		"Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 Edg/131.0.0.0 | Windows의 Edge",
		"Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:133.0) Gecko/20100101 Firefox/133.0 | Windows의 Firefox",
		"Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1 | iPhone의 Safari",
		"Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/131.0.6778.73 Mobile/15E148 Safari/604.1 | iPhone의 Chrome",
		"Mozilla/5.0 (Linux; Android 14; SM-S921N) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36 | Android의 Chrome",
		"curl/8.7.1 | 알 수 없는 기기",
	})
	@DisplayName("#280 Q7 User-Agent에서 기기와 브라우저의 대표 이름만 읽는다")
	void describesKnownAgents(String userAgent, String expected) {
		assertThat(DeviceNames.describe(userAgent.strip())).isEqualTo(expected);
	}

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = { "   " })
	@DisplayName("#280 Q7 User-Agent가 없으면 알 수 없는 기기다")
	void unknownWhenMissing(String userAgent) {
		assertThat(DeviceNames.describe(userAgent)).isEqualTo(DeviceNames.UNKNOWN);
	}

}
