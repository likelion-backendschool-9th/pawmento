package com.pawmento.member.application.port.in;

import java.time.Instant;
import java.util.List;

// hasPassword: 비밀번호 로그인이 되는지. false이고 연결이 하나뿐이면 화면이 다른 방법을 연결해 두라고 안내한다.
// 제공자 사용자 id는 담지 않는다 (#109-S5)
public record SocialAccountsResult(boolean hasPassword, List<LinkedSocialAccount> socialAccounts) {

	public record LinkedSocialAccount(String provider, Instant linkedAt) {
	}
}
