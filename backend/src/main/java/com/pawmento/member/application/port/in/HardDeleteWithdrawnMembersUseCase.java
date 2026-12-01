package com.pawmento.member.application.port.in;

// 보관 마감이 지난 탈퇴 회원을 지운다. 지운 회원 수를 돌려준다 (#155-R6)
public interface HardDeleteWithdrawnMembersUseCase {
	int deleteExpired();
}
