package com.pawmento.member.application.port.in;

// 회원 기본 조회와 같은 대상만 읽는다. 그 밖은 회원 없음이다 (#1017-R4)
public interface ListMemberSuspensionsUseCase {

	int LIMIT = 50;

	MemberSuspensionHistory list(Long memberId);
}
