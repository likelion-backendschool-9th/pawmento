package com.pawmento.admin.adapter.out.member;

import com.pawmento.admin.application.port.out.LoadSignupCompletionsPort;
import com.pawmento.member.application.port.in.ListSignupCompletionsQuery;
import com.pawmento.member.application.port.in.ListSignupCompletionsUseCase;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 가입 완료 판정과 시각은 member 입력 포트가 정한다. 관리자 쪽은 받은 시각을 한국 시간 날짜로 묶기만 한다 (#815)
@Component
@RequiredArgsConstructor
class MemberSignupCompletionsAdapter implements LoadSignupCompletionsPort {
  private final ListSignupCompletionsUseCase signupCompletions;

  public List<Instant> completedBetween(Instant from, Instant toExclusive) {
    return signupCompletions.list(new ListSignupCompletionsQuery(from, toExclusive));
  }
}
