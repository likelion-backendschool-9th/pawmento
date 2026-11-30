package com.pawmento.member.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.InvalidCredentialsException;
import com.pawmento.member.application.port.in.LoginMemberCommand;
import com.pawmento.member.application.port.in.LoginMemberResult;
import com.pawmento.member.application.port.in.LoginMemberUseCase;
import com.pawmento.member.application.port.in.MemberResult;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.HashPasswordPort;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class LoginMemberService implements LoginMemberUseCase {
	private final LoadMemberPort loadMemberPort;
	private final HashPasswordPort passwordHasher;
	private final IssueTokenPort tokenIssuer;

	@Override
	@Transactional(readOnly = true)
	public LoginMemberResult login(LoginMemberCommand command) {
		Member member = loadMemberPort.loadByEmail(Member.normalizeEmail(command.email())).orElse(null);
		if (member == null || !member.hasPassword()) {
			passwordHasher.matches(command.rawPassword(), null);
			throw new InvalidCredentialsException();
		}
		if (!passwordHasher.matches(command.rawPassword(), member.getPasswordHash())) {
			throw new InvalidCredentialsException();
		}
		if (member.isWithdrawn()) {
			throw new InvalidCredentialsException();
		}
		return new LoginMemberResult(tokenIssuer.issue(member.getId(), member.getRole(), member.getAuthVersion()), MemberResult.from(member));
	}
}
