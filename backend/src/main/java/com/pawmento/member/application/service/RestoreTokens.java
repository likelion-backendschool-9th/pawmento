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
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest);
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("복구 토큰을 해시할 수 없습니다.", e);
		}
	}
}