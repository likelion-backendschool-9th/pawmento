package com.pawmento.member.application.port.in;

import java.util.function.Supplier;

// 회원 위치 게이트. 위치 쓰기·외부 위치 전송과 전체 철회 수락을 회원 단위로 줄 세운다 (#597 경합 6~8, #774).
// 트랜잭션 밖에서 가장 먼저 부른다. 잠금 순서는 회원 게이트 → 반려동물 게이트 → 행 잠금이다.
// 시간 안에 못 잡으면 MemberLocationGateUnavailableException(503)이다
public interface MemberLocationGateUseCase {

	<T> T execute(Long memberId, Supplier<T> action);
}
