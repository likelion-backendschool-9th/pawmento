package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.DeclineConsentUseCase;
import com.pawmento.member.application.port.out.HandOverOwnedPetsPort;
import com.pawmento.member.application.port.out.LeaveAllFamiliesPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SerializeWithdrawalsPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class DeclineConsentService implements DeclineConsentUseCase {

	private final SerializeWithdrawalsPort serializeWithdrawalsPort;

	private final LoadMemberPort loadMemberPort;

	private final HandOverOwnedPetsPort handOverOwnedPetsPort;

	private final LeaveAllFamiliesPort leaveAllFamiliesPort;

	private final SaveMemberPort saveMemberPort;

	private final Clock clock;

	// #506-S10 막 가입한 회원(0)이 동의하지 않으면 일반 탈퇴(#155)와 같은 절차로 탈퇴시키되 보관 없이 둔다.
	// 막기를 껐다 켠 사이 가족 가입·글쓰기를 했어도 다음 하드 삭제가 작성물·관계까지 정리한다(#511). 회원 행을 직접 지우지 않는다.
	// 본인 확인은 하지 않는다. 로그인한 본인이 동의 화면에서 직접 누른 요청이다.
	// 기존 회원(null)·옛 버전 동의 회원은 기록이 있을 수 있어 그대로 두고, 컨트롤러가 쿠키만 지운다 (#532 리뷰)
	@Override
	@Transactional
	public void decline(Long memberId) {
		// 탈퇴끼리 겹치지 않게 차례를 기다린 뒤 회원 행을 잠근다. 순서는 WithdrawMemberService와 같다 (#155-S7, #155-S19)
		serializeWithdrawalsPort.waitForTurn();
		Member member = loadMemberPort.loadForWithdrawal(memberId).orElse(null);
		if (member == null || !member.isAwaitingSignUpConsent()) {
			return;
		}
		// 넘겨받을 사람을 고르지 않으면(빈 목록) 가장 먼저 가족이 된 회원이 이어받는다 (#155-S5).
		// null이 아니라 빈 목록을 넘긴다. 어댑터가 목록을 바로 돈다 (WithdrawMemberCommand와 같음)
		handOverOwnedPetsPort.handOver(member.getId(), List.of());
		leaveAllFamiliesPort.leaveAll(member.getId());
		member.withdrawWithoutRetention(Instant.now(clock));
		saveMemberPort.save(member);
	}
}
