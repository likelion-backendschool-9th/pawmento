package com.pawmento.member.application.port.out;

import java.util.function.Supplier;

// 회원 단위 세션 잠금을 잡은 채 action을 실행하고 놓는다 (#774)
public interface MemberLocationLockPort {

	<T> T withLock(Long memberId, Supplier<T> action);
}
