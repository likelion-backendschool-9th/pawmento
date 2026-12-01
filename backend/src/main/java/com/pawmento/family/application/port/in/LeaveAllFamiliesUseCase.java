package com.pawmento.family.application.port.in;

// 탈퇴한 회원이 가족으로 들어간 반려동물에서 모두 빠진다 (#155-S21)
public interface LeaveAllFamiliesUseCase {
	void leaveAll(LeaveAllFamiliesCommand command);
}