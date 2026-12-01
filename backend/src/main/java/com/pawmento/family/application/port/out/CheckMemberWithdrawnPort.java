package com.pawmento.family.application.port.out;

// 가입하려는 회원을 잠그고 탈퇴했는지 본다. 탈퇴와 동시에 가입해 가족 줄이 남는 것을 막는다 (#155-S21)
public interface CheckMemberWithdrawnPort {
	boolean lockAndCheckWithdrawn(Long memberId);
}