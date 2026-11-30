package com.pawmento.member.application.port.out;

// 탈퇴할 때 다른 회원의 반려동물 가족에서 모두 빠진다. 가족 규칙은 family가 안다 (#155-S21)
public interface LeaveAllFamiliesPort {
	void leaveAll(Long memberId);
}