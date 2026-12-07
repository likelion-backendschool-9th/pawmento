package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.stereotype.Service;

import com.pawmento.member.application.exception.UnsupportedSocialProviderException;
import com.pawmento.member.application.port.in.IssueSocialLinkStateCommand;
import com.pawmento.member.application.port.in.IssueSocialLinkStateUseCase;
import com.pawmento.member.application.port.in.SocialLinkStateResult;
import com.pawmento.member.application.port.out.SaveSocialLinkStatePort;
import com.pawmento.member.application.port.out.SocialLinkState;
import com.pawmento.member.domain.AuthProvider;

import lombok.RequiredArgsConstructor;

// 연결 시작: state와 브라우저 확인값을 새로 만들고 해시만 저장한다. 유효 10분 (#109-R4)
@Service
@RequiredArgsConstructor
public class IssueSocialLinkStateService implements IssueSocialLinkStateUseCase {

	static final Duration VALID_FOR = Duration.ofMinutes(10);

	private final SaveSocialLinkStatePort saveSocialLinkStatePort;
	private final SocialLinkTokens tokens;
	private final Clock clock;

	@Override
	public SocialLinkStateResult issue(IssueSocialLinkStateCommand command) {
		AuthProvider provider = AuthProvider.findSocial(command.provider())
			.orElseThrow(UnsupportedSocialProviderException::new);
		String state = tokens.newToken();
		String browserToken = tokens.newToken();
		Instant now = Instant.now(clock);
		// 같은 브라우저에서 새로 시작하면 이전에 시작한 연결은 무효다 (#109-S21)
		String previous = command.previousBrowserToken() == null || command.previousBrowserToken().isBlank()
				? null
				: tokens.hash(command.previousBrowserToken());
		saveSocialLinkStatePort.replace(previous, new SocialLinkState(command.memberId(), provider, tokens.hash(state),
				tokens.hash(browserToken), now.plus(VALID_FOR)), now);
		return new SocialLinkStateResult(state, browserToken, VALID_FOR);
	}
}
