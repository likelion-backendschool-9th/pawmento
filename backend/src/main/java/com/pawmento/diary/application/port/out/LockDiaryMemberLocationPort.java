package com.pawmento.diary.application.port.out;

import java.util.function.Supplier;

// 회원 위치 게이트. 위치 쓰기·네이버 전송을 같은 회원의 전체 철회 수락과 줄 세운다 (#597 경합 6~8, #776).
// 트랜잭션 밖에서 가장 먼저 잡는다. 잠금 순서는 회원 게이트 → 반려동물 게이트(LocationDisclosureGatePort) → 행 잠금이다.
// 시간 안에 못 잡으면 503이다
public interface LockDiaryMemberLocationPort {
  <T> T execute(Long memberId, Supplier<T> action);
}
