package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.ListSocialAccountsUseCase;
import com.pawmento.member.application.port.in.SocialAccountsResult;
import com.pawmento.member.application.port.in.SocialAccountsResult.LinkedSocialAccount;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LoadSocialAccountsPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// #109-S5 비밀번호가 있는지와 연결한 소셜 계정(제공자·연결 시각)을 돌려준다. 제공자 사용자 id는 내보내지 않는다
@Service
@RequiredArgsConstructor
public class ListSocialAccountsService implements ListSocialAccountsUseCase {

	private final LoadMemberPort loadMemberPort;
	private final LoadSocialAccountsPort loadSocialAccountsPort;

	@Override
	@Transactional(readOnly = true)
	public SocialAccountsResult list(Long memberId) {
		Member member = loadMemberPort.loadById(memberId).orElseThrow(MemberNotFoundException::new);
		return new SocialAccountsResult(member.hasPassword(), loadSocialAccountsPort.loadByMember(memberId).stream()
				.map(account -> new LinkedSocialAccount(account.getProvider().name(), account.getLinkedAt()))
				.toList());
	}
}
