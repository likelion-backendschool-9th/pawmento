package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.RestoreNotAllowedException;
import com.pawmento.member.application.port.in.LoginMemberResult;
import com.pawmento.member.application.port.in.MemberResult;
import com.pawmento.member.application.port.in.RestoreMemberCommand;
import com.pawmento.member.application.port.in.RestoreMemberUseCase;
import com.pawmento.member.application.port.out.DeleteRestoreTokenPort;
import com.pawmento.member.application.port.out.IssueTokenPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.LoadRestoreTokenPort;
import com.pawmento.member.application.port.out.RestoreTicket;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 회원 행을 먼저 잠그고 토큰을 쓴다. 토큰을 먼저 잠그면, 같은 회원의 토큰 둘로 동시에 복구할 때
// 한쪽이 "남은 토큰 전부 삭제"에서 다른 쪽 토큰을 기다리고 다른 쪽은 회원 잠금을 기다려 서로 막힌다 (#155-S12)
@Service
@RequiredArgsConstructor
public class RestoreMemberService implements RestoreMemberUseCase {
	private final RestoreTokens restoreTokens;
	private final LoadRestoreTokenPort loadRestoreTokenPort;
	private final DeleteRestoreTokenPort deleteRestoreTokenPort;
	private final LoadMemberPort loadMemberPort;
	private final SaveMemberPort saveMemberPort;
	private final IssueTokenPort issueTokenPort;
	private final Clock clock;

	@Override
	@Transactional
	public LoginMemberResult restore(RestoreMemberCommand command) {
		String token = command.restoreToken();
		// 창을 연 로그인 시도의 토큰인지 먼저 본다. 다르면 토큰을 쓰지 않아 다른 탭의 복구는 그대로 할 수 있다 (#701-S7)
		if (token == null || token.isBlank() || !restoreTokens.matches(token, command.restoreKey())) {
			throw new RestoreNotAllowedException();
		}
		Instant now = Instant.now(clock);
		RestoreTicket ticket = loadRestoreTokenPort.loadUsable(restoreTokens.hash(token), now)
				.orElseThrow(RestoreNotAllowedException::new);

		Member member = loadMemberPort.loadForRestore(ticket.memberId()).orElseThrow(RestoreNotAllowedException::new);
		// 잠금을 기다리는 사이 같은 토큰을 다른 요청이 먼저 썼으면 여기서 0행이다
		if (!deleteRestoreTokenPort.spend(ticket.tokenId())) {
			throw new RestoreNotAllowedException();
		}
		// 다른 토큰으로 이미 복구됐거나(ACTIVE), 마감이 지났거나, 그 뒤 다시 탈퇴해 세대가 바뀌었으면 막는다
		if (!member.isRestorableAt(now) || member.getAuthVersion() != ticket.authVersion()) {
			throw new RestoreNotAllowedException();
		}

		member.cancelWithdrawal();
		saveMemberPort.save(member);
		deleteRestoreTokenPort.deleteAllOf(member.getId());
		String accessToken = issueTokenPort.issue(member.getId(), member.getRole(), member.getAuthVersion());
		return LoginMemberResult.loggedIn(accessToken, MemberResult.from(member));
	}
}
