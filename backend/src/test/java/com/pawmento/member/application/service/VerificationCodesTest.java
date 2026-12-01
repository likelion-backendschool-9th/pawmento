package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Base64;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.random.RandomGenerator;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class VerificationCodesTest {

	@Test
	@DisplayName("#279-S1 [보안] 6자리 번호를 생성하고 설정한 비밀키 또는 임시 키에서 인증번호 전용 HMAC 키를 만든다")
	void generatesCodesAndHashesWithDedicatedKey() {
		// 키 = HMAC("test-secret", "pawmento-email-verification"), 값 = HMAC(키, "123456")
		assertThat(new VerificationCodes("test-secret").hash("123456"))
				.isEqualTo("b766dbcbe1184c1528f548d72be07a3d0cb563f83d90879c7d4da655062983c7");

		String hash = new VerificationCodes("test-secret").hash("123456");

		assertThat(new VerificationCodes("other-secret").hash("123456")).as("비밀키=%s", "other-secret").isNotEqualTo(hash);
		// 같은 비밀키·같은 입력을 초대 코드 전용 키("pawmento-invite-code")로 해시한 값과는 다르다
		assertThat(hash).as("키 용도=%s", "초대 코드").isNotEqualTo("9cef5a926a927af8a21553bcd4286eb1c85934eb9dfaff14213dbdda877256ba");

		VerificationCodes first = new VerificationCodes("");
		VerificationCodes second = new VerificationCodes(null);

		assertThat(first.hash("123456")).as("비밀키=%s", "빈 문자열").isEqualTo(first.hash("123456"));
		assertThat(first.hash("123456")).as("비밀키=%s", "null").isNotEqualTo(second.hash("123456"));

		VerificationCodes codes = new VerificationCodes("test-secret");
		Set<String> seen = new HashSet<>();

		for (int i = 0; i < 1_000; i++) {
			String code = codes.newCode();
			assertThat(code).as("생성 순번=%s", i).matches("\\d{6}");
			seen.add(code);
		}
		assertThat(seen).hasSizeGreaterThan(900);

		Locale original = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("ar-EG"));
			VerificationCodes localizedCodes = new VerificationCodes("test-secret", scripted(42, 999_999));

			assertThat(localizedCodes.newCode()).as("ar-EG 난수=%s", 42).isEqualTo("000042");
			assertThat(localizedCodes.newCode()).as("ar-EG 난수=%s", 999_999).isEqualTo("999999").matches("[0-9]{6}");
		}
		finally {
			Locale.setDefault(original);
		}
	}

	@Test
	@DisplayName("#279-S5 [보안] 가입 토큰은 32바이트 무작위를 URL에 안전한 Base64(43자)로 만들고, 매번 다르다")
	void newTokenIsRandomUrlSafe() {
		VerificationCodes codes = new VerificationCodes("test-secret");
		Set<String> seen = new HashSet<>();

		for (int i = 0; i < 100; i++) {
			String token = codes.newToken();
			assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]{43}");
			assertThat(Base64.getUrlDecoder().decode(token)).hasSize(32);
			seen.add(token);
		}
		assertThat(seen).hasSize(100);
		assertThat(codes.hash(codes.newToken())).hasSize(64);
	}

	// 정해 둔 순서대로 번호를 뽑는 가짜 난수
	private static RandomGenerator scripted(Integer... values) {
		Iterator<Integer> next = List.of(values).iterator();
		return new RandomGenerator() {
			@Override
			public long nextLong() {
				throw new UnsupportedOperationException();
			}

			@Override
			public int nextInt(int bound) {
				return next.next();
			}
		};
	}

}
