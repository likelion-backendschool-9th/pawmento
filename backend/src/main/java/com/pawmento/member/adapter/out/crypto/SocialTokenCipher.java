package com.pawmento.member.adapter.out.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.pawmento.member.application.port.out.EncryptSocialTokenPort;

// AES-256-GCM. 저장 값은 Base64(IV 12바이트 + 암호문·인증 태그). 키 문자열은 SHA-256으로 32바이트로 맞춘다 (#155-S28)
@Component
class SocialTokenCipher implements EncryptSocialTokenPort {

	private static final Logger log = LoggerFactory.getLogger(SocialTokenCipher.class);
	private static final String ALGORITHM = "AES/GCM/NoPadding";
	private static final int IV_BYTES = 12;
	private static final int TAG_BITS = 128;

	private final SecretKeySpec key;
	private final SecureRandom random = new SecureRandom();

	SocialTokenCipher(@Value("${pawmento.oauth.token-key:}") String secret) {
		if (secret == null || secret.isBlank()) {
			log.warn("SOCIAL_TOKEN_KEY가 없어 소셜 refresh 토큰을 저장하지 않습니다. 하드 삭제 때 구글 연결 끊기를 건너뜁니다.");
			this.key = null;
		}
		else {
			this.key = new SecretKeySpec(sha256(secret), "AES");
		}
	}

	@Override
	public Optional<String> encrypt(String rawToken) {
		if (key == null) {
			return Optional.empty();
		}
		try {
			byte[] iv = new byte[IV_BYTES];
			random.nextBytes(iv);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
			byte[] encrypted = cipher.doFinal(rawToken.getBytes(StandardCharsets.UTF_8));
			byte[] stored = ByteBuffer.allocate(IV_BYTES + encrypted.length).put(iv).put(encrypted).array();
			return Optional.of(Base64.getEncoder().encodeToString(stored));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("소셜 토큰을 암호화할 수 없습니다.", e);
		}
	}

	@Override
	public Optional<String> decrypt(String storedToken) {
		if (key == null || storedToken == null) {
			return Optional.empty();
		}
		try {
			byte[] stored = Base64.getDecoder().decode(storedToken);
			Cipher cipher = Cipher.getInstance(ALGORITHM);
			cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, stored, 0, IV_BYTES));
			byte[] raw = cipher.doFinal(stored, IV_BYTES, stored.length - IV_BYTES);
			return Optional.of(new String(raw, StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException | IllegalArgumentException e) {
			// 키가 바뀌었거나 값이 깨졌다. 연결 끊기만 건너뛰면 되므로 실패로 만들지 않는다
			log.warn("소셜 토큰을 복호화하지 못했습니다: {}", e.getClass().getSimpleName());
			return Optional.empty();
		}
	}

	private static byte[] sha256(String secret) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
		}
		catch (GeneralSecurityException e) {
			throw new IllegalStateException("SHA-256을 쓸 수 없습니다.", e);
		}
	}
}
