package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.exception.WithdrawalConfirmationFailedException;
import com.pawmento.member.application.exception.WithdrawalMemberMismatchException;
import com.pawmento.member.application.port.in.WithdrawMemberCommand;
import com.pawmento.member.application.port.in.WithdrawMemberUseCase;
import com.pawmento.member.application.port.out.HandOverOwnedPetsPort;
import com.pawmento.member.application.port.out.HashPasswordPort;
import com.pawmento.member.application.port.out.LeaveAllFamiliesPort;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.application.port.out.SerializeWithdrawalsPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

// 본인을 한 번 더 확인한 뒤 탈퇴 대기로 바꾼다. 행은 지우지 않고 30일 보관한다 (#155-S1, #155-S27)
// 소유한 반려동물은 가족에게 넘기고(#155-R2), 다른 회원의 반려동물 가족에서는 바로 빠진다(#155-S21).
// 같은 트랜잭션이라 하나라도 실패하면 탈퇴도 되돌아간다 (#155-S19)
@Service
@RequiredArgsConstructor
public class WithdrawMemberService implements WithdrawMemberUseCase {
	private final LoadMemberPort loadMemberPort;
	private final SaveMemberPort saveMemberPort;
	private final HashPasswordPort passwordHasher;
	private final HandOverOwnedPetsPort handOverOwnedPetsPort;
	private final LeaveAllFamiliesPort leaveAllFamiliesPort;
	private final SerializeWithdrawalsPort serializeWithdrawalsPort;
	private final Clock clock;

	@Override
	@Transactional
	public void withdraw(WithdrawMemberCommand command) {
		// 다른 탭에서 계정이 바뀌어 창에서 확인한 회원이 아니면, 잠금·상태 변경 전에 거절한다 (#155-S27, #798 리뷰)
		if (!command.memberId().equals(command.confirmedMemberId())) throw new WithdrawalMemberMismatchException();
		// 탈퇴끼리 겹치지 않게 차례를 기다린다. 회원·반려동물 행을 잠그기 전에 잡아야 순서가 엇갈리지 않는다 (#155-S7, #155-S19)
		serializeWithdrawalsPort.waitForTurn();
        // 회원 행을 잠그고 읽어, 그 사이 커밋된 비밀번호·닉네임 변경을 탈퇴 저장이 옛 값으로 덮지 않게 한다
		Member member = loadMemberPort.loadForWithdrawal(command.memberId()).orElseThrow(MemberNotFoundException::new);
		confirmIdentity(member, command);
		handOverOwnedPetsPort.handOver(member.getId(), command.transfers());
		leaveAllFamiliesPort.leaveAll(member.getId());
		member.withdraw(Instant.now(clock));
		saveMemberPort.save(member);
	}

	// 비밀번호가 있으면(소셜을 연결했어도) 비밀번호로, 소셜로만 가입했으면 가입 이메일로 확인한다.
	// 이메일 입력은 실수로 탈퇴하는 것을 막는 확인이고, 제공자 재인증은 아니다
	private void confirmIdentity(Member member, WithdrawMemberCommand command) {
		if (member.hasPassword()) {
			String password = command.password();
			if (password == null || password.isBlank() || !passwordHasher.matches(password, member.getPasswordHash())) {
				throw new WithdrawalConfirmationFailedException("비밀번호가 맞지 않아요.");
			}
			return;
		}
		String email = command.email();
		if (email == null || email.isBlank() || !Member.normalizeEmail(email).equals(member.getEmail())) {
			throw new WithdrawalConfirmationFailedException("가입한 이메일과 맞지 않아요.");
		}
	}
}
