package com.pawmento.member.application.port.in;

// 복구 안내를 받은 브라우저에서 마감 전에 복구하면 탈퇴 전 상태로 돌아오고 로그인된다 (#155-R4)
public interface RestoreMemberUseCase {
	LoginMemberResult restore(RestoreMemberCommand command);
}
