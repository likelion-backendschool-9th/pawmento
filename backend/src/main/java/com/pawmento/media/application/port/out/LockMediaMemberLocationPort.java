package com.pawmento.media.application.port.out;

import java.util.function.Supplier;

// 회원 위치 게이트. 사진 위치 동의를 기록하는 업로드를 같은 회원의 전체 철회 수락과 줄 세운다 (#597 경합 6~8, #776).
// 트랜잭션 밖에서 가장 먼저 잡는다. 시간 안에 못 잡으면 503이다
public interface LockMediaMemberLocationPort {
  <T> T execute(Long memberId, Supplier<T> action);
}
