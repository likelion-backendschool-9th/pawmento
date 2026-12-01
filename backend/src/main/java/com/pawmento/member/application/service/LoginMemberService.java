package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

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
	private final RestoreGuidance restoreGuidance;
	private final Clock clock;

	// 탈퇴 대기 회원이면 복구 토큰을 저장하므로 읽기 전용이 아니다
	@Override
	@Transactional
	public LoginMemberResult login(LoginMemberCommand command) {
		Member member = loadMemberPort.loadByEmail(Member.normalizeEmail(command.email())).orElse(null);
		if (member == null || !member.hasPassword()) {
			passwordHasher.matches(command.rawPassword(), null);
			throw new InvalidCredentialsException();
		}
		if (!passwordHasher.matches(command.rawPassword(), member.getPasswordHash())) {
			throw new InvalidCredentialsException();
		}
		// 비밀번호까지 맞은 뒤에만 탈퇴 대기를 알린다. 틀리면 탈퇴 여부와 상관없이 같은 401이다 (#155-S10)
		if (member.isWithdrawn()) {
			return restoreGuidance.offer(member, Instant.now(clock)).orElseThrow(InvalidCredentialsException::new);
		}
		return LoginMemberResult.loggedIn(tokenIssuer.issue(member.getId(), member.getRole(), member.getAuthVersion()),
				MemberResult.from(member));
	}
}