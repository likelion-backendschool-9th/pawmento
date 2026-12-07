package com.pawmento.diary.adapter.out.member;

import com.pawmento.diary.application.port.out.LockDiaryMemberLocationPort;
import com.pawmento.member.application.port.in.MemberLocationGateUseCase;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 회원 위치 게이트를 member의 입력 포트로 잡는다 (#776)
@Component
@RequiredArgsConstructor
class DiaryMemberLocationGateAdapter implements LockDiaryMemberLocationPort {
  private final MemberLocationGateUseCase memberLocationGate;

  @Override
  public <T> T execute(Long memberId, Supplier<T> action) {
    return memberLocationGate.execute(memberId, action);
  }
}
