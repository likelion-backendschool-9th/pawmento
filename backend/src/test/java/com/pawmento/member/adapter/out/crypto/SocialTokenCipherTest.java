package com.pawmento.member.adapter.out.crypto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

// 시나리오는 docs/member/withdrawal.md의 #155-S28에 있다. 저장·조회는 WithdrawalRestoreScenarioTest가 본다
class SocialTokenCipherTest {

	@Test
	@DisplayName("#155-S28 같은 키로 풀면 원문과 같고, 같은 원문도 매번 다른 암호문이며, 다른 키나 키 없이는 풀지 못하고 키가 없으면 암호화하지 않는다")
	void encryptsWithRandomIvAndOnlySameKeyDecrypts() {
		SocialTokenCipher cipher = new SocialTokenCipher("test-only-social-token-key");

		String first = cipher.encrypt("refresh-token-1").orElseThrow();
		String second = cipher.encrypt("refresh-token-1").orElseThrow();

		assertThat(first).as("원문이 그대로 보이지 않는다").doesNotContain("refresh-token-1");
		assertThat(first).as("IV를 매번 새로 뽑는다").isNotEqualTo(second);
		assertThat(cipher.decrypt(first)).as("같은 키").contains("refresh-token-1");
		assertThat(new SocialTokenCipher("other-key").decrypt(first)).as("다른 키").isEmpty();
		assertThat(cipher.decrypt("not-base64!")).as("깨진 값").isEmpty();

		SocialTokenCipher noKey = new SocialTokenCipher("");
		assertThat(noKey.encrypt("refresh-token-1")).as("키 없음: 암호화").isEmpty();
		assertThat(noKey.decrypt(first)).as("키 없음: 복호화").isEmpty();
	}
}
