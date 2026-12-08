package com.pawmento.map.application.port.out;

import java.util.function.Supplier;

// 회원 위치 게이트. 저장된 산책 위치의 외부 지도 전송을 같은 회원의 전체 철회 수락과 줄 세운다 (#597 경합 7, #979 리뷰).
// 트랜잭션 밖에서 잡는다. 시간 안에 못 잡으면 503이다
public interface LockMemberLocationPort {

	<T> T execute(Long memberId, Supplier<T> action);

}
