package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.DeclineConsentUseCase;
import com.pawmento.member.application.port.out.CheckOwnedPetsPort;
import com.pawmento.member.application.port.out.HardDeleteMemberPort;
import com.pawmento.member.application.port.out.LockMemberForHardDeletePort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeclineConsentService implements DeclineConsentUseCase {

	private final LockMemberForHardDeletePort lockMemberPort;

	private final CheckOwnedPetsPort checkOwnedPetsPort;

	private final HardDeleteMemberPort hardDeleteMemberPort;

	private final Clock clock;

	// #506-S10 동의하지 않은 사람의 개인정보를 남기지 않으려고, 막 가입해 기록이 없는 회원(0)만 30일 보관 없이 지운다.
	// 기존 회원(null)·옛 버전 동의 회원은 기록이 있을 수 있어 지우지 않는다. 계정을 지우려면 일반 탈퇴(#155)를 쓴다.
	// 소셜 계정은 하드 삭제처럼 연결 끊기 대기열에 올리고, 끊기는 매일 하드 삭제 작업이 한다
	@Override
	@Transactional
	public void decline(Long memberId) {
		Member member = lockMemberPort.lockForHardDelete(memberId).orElse(null);
		if (member == null || !member.isAwaitingSignUpConsent()) {
			return;
		}
		// 막혀 있어 반려동물을 만들 수 없지만, 설정을 껐다 켠 경우 등에 대비해 기록이 있으면 지우지 않는다
		if (checkOwnedPetsPort.ownsPets(memberId)) {
			return;
		}
		hardDeleteMemberPort.hardDelete(memberId, Instant.now(clock));
	}
}
