package com.pawmento.member.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

import org.springframework.stereotype.Component;

// 복구 토큰을 만들고 저장용 해시를 만든다 (#155-R3).
// 32바이트 무작위라 맞혀 볼 수 없어 비밀 키 없이 SHA-256으로 충분하다. DB가 새도 원문 토큰은 알 수 없다
@Component
public class RestoreTokens {

	private static final int TOKEN_BYTES = 32;

	private final SecureRandom random = new SecureRandom();

	public String newToken() {
		byte[] bytes = new byte[TOKEN_BYTES];
		random.nextBytes(bytes);
		return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
	}

	public String hash(String token) {
		return sha256(token);
	}

	// 복구 안내(409) 본문에 함께 주는 공개 값. 화면은 이 값을 복구 요청에 실어, 창을 연 로그인 시도의 토큰으로만 복구하게 한다.
	// 쿠키는 탭끼리 함께 써서 다른 탭의 복구 안내가 쿠키를 바꿀 수 있기 때문이다. 저장 해시와 섞이지 않게 접두사를 붙인다 (#701-S7, #777 리뷰)
	public String key(String token) {
		return sha256("restore-key:" + token).substring(0, 32);
	}

	// 쿠키의 토큰이 화면이 보낸 키와 같은 로그인 시도의 것인지. 시간 차로 값을 알아내지 못하게 일정 시간으로 비교한다
	public boolean matches(String token, String key) {
		return key != null && MessageDigest.isEqual(
				key(token).getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8));
	}

	private static String sha256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("복구 토큰을 해시할 수 없습니다.", e);
		}
	}
}