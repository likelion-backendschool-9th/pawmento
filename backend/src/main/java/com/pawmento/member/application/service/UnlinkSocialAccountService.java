package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.LastLoginMethodException;
import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.exception.UnsupportedSocialProviderException;
import com.pawmento.member.application.port.in.UnlinkSocialAccountCommand;
import com.pawmento.member.application.port.in.UnlinkSocialAccountUseCase;
import com.pawmento.member.application.port.out.DeleteSocialAccountPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LoadSocialAccountsPort;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.SocialAccount;

import lombok.RequiredArgsConstructor;

// 소셜 계정 해제 (#109-R5). 회원 행을 잠근 뒤 로그인 방법을 세고, 하나 이상 남을 때만 뗀다.
// 잠금 때문에 같은 회원의 동시 해제는 줄을 서서, 둘 다 떼어 0개가 되는 일이 없다 (#109-S14)
@Service
@RequiredArgsConstructor
public class UnlinkSocialAccountService implements UnlinkSocialAccountUseCase {

	private final LoadMemberPort loadMemberPort;
	private final LoadSocialAccountsPort loadSocialAccountsPort;
	private final DeleteSocialAccountPort deleteSocialAccountPort;

	@Override
	@Transactional
	public void unlink(UnlinkSocialAccountCommand command) {
		AuthProvider provider = AuthProvider.findSocial(command.provider())
			.orElseThrow(UnsupportedSocialProviderException::new);
		Member member = loadMemberPort.loadForLoginMethodChange(command.memberId())
			.filter(found -> !found.isWithdrawn())
			.orElseThrow(MemberNotFoundException::new);
		var accounts = loadSocialAccountsPort.loadByMember(member.getId());
		// 연결되지 않은 제공자를 떼 달라는 요청은 이미 원하는 상태라 그대로 성공이다 (계획의 가정)
		if (accounts.stream().map(SocialAccount::getProvider).noneMatch(provider::equals)) {
			return;
		}
		int remaining = (member.hasPassword() ? 1 : 0) + accounts.size() - 1;
		if (remaining < 1) {
			throw new LastLoginMethodException();
		}
		deleteSocialAccountPort.delete(member.getId(), provider);
	}
}
