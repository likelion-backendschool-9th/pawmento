package com.pawmento.member.application.port.in;

import java.util.Optional;

// 지금 정지를 잠그지 않고 읽는다. 쓰기 확인(community·report)과 회원 정보 응답이 부른다 (#1017-R3·R7)
public interface CheckMemberSuspensionUseCase {

	Optional<ActiveMemberSuspension> findActive(Long memberId);

	// 정지 중이면 MemberSuspendedException(403 MEMBER_SUSPENDED)을 던진다. community·report의 쓰기 확인이 부른다 (#1017-R3)
	void requireNotSuspended(Long memberId);
}
