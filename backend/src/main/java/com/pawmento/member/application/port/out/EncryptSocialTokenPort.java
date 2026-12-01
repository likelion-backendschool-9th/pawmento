package com.pawmento.member.application.port.out;

import java.util.Optional;

// 소셜 refresh 토큰을 DB에 원문으로 두지 않는다. 키가 없으면 비어 있고 저장하지 않는다 (#155-S28)
public interface EncryptSocialTokenPort {
	Optional<String> encrypt(String rawToken);

	// 하드 삭제의 연결 끊기에서 쓴다. 키가 없거나 값이 깨졌으면 비어 있다
	Optional<String> decrypt(String storedToken);
}
