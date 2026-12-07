package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.InvalidSocialLinkStateException;
import com.pawmento.member.application.exception.UnsupportedSocialProviderException;
import com.pawmento.member.application.port.in.LinkSocialAccountCommand;
import com.pawmento.member.application.port.in.LinkSocialAccountUseCase;
import com.pawmento.member.application.port.in.ListSocialAccountsUseCase;
import com.pawmento.member.application.port.in.SocialAccountsResult;
import com.pawmento.member.application.port.out.ConsumeSocialLinkStatePort;
import com.pawmento.member.application.port.out.EncryptSocialTokenPort;
import com.pawmento.member.application.port.out.LinkSocialAccountPort;
import com.pawmento.member.application.port.out.LoadSocialProfilePort;
import com.pawmento.member.application.port.out.SaveSocialRefreshTokenPort;
import com.pawmento.member.application.port.out.SocialProfile;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.SocialAccount;

import lombok.RequiredArgsConstructor;

// 소셜 계정 연결 완료 (#109-R4). 연결 요청을 먼저 소비한 뒤에만 제공자를 부르고, 받은 계정을 이 회원에 붙인다.
// 제공자 HTTP 호출이 끼어 있어 @Transactional을 걸지 않는다. 소비와 저장은 각 포트가 자기 트랜잭션으로 한다
@Service
@RequiredArgsConstructor
public class LinkSocialAccountService implements LinkSocialAccountUseCase {

	private final ConsumeSocialLinkStatePort consumeSocialLinkStatePort;
	private final LoadSocialProfilePort loadSocialProfilePort;
	private final LinkSocialAccountPort linkSocialAccountPort;
	private final EncryptSocialTokenPort encryptSocialTokenPort;
	private final SaveSocialRefreshTokenPort saveSocialRefreshTokenPort;
	private final ListSocialAccountsUseCase listSocialAccounts;
	private final SocialLinkTokens tokens;
	private final Clock clock;

	@Override
	public SocialAccountsResult link(LinkSocialAccountCommand command) {
		AuthProvider provider = AuthProvider.findSocial(command.provider())
			.orElseThrow(UnsupportedSocialProviderException::new);
		// state나 쿠키가 없으면 소비할 것도 없다. 제공자를 부르지 않는다 (#109-S17)
		if (isBlank(command.state()) || isBlank(command.browserToken())) {
			throw new InvalidSocialLinkStateException();
		}
		Instant now = Instant.now(clock);
		boolean consumed = consumeSocialLinkStatePort.consume(tokens.hash(command.state()),
				tokens.hash(command.browserToken()), command.memberId(), provider, now);
		if (!consumed) {
			throw new InvalidSocialLinkStateException();
		}
		// 여기서 제공자가 거절해도 연결 요청은 이미 지워져 같은 state로 다시 할 수 없다 (#109-S20)
		SocialProfile profile = loadSocialProfilePort.load(provider, command.code(), command.state(),
				command.redirectUri());
		linkSocialAccountPort.link(SocialAccount.link(command.memberId(), provider, profile.providerUserId(), now));
		storeRefreshToken(profile);
		return listSocialAccounts.list(command.memberId());
	}

	// 구글이 refresh 토큰을 줬으면 암호화해 저장한다. 하드 삭제 때 연결을 끊는 데 쓴다 (#155-S28, 소셜 로그인과 같음)
	private void storeRefreshToken(SocialProfile profile) {
		String token = profile.refreshToken();
		if (isBlank(token)) {
			return;
		}
		encryptSocialTokenPort.encrypt(token).ifPresent(encrypted -> saveSocialRefreshTokenPort
			.saveRefreshToken(profile.provider(), profile.providerUserId(), encrypted));
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}
}
