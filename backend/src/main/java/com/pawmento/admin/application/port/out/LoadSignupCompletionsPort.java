package com.pawmento.admin.application.port.out;

import java.time.Instant;
import java.util.List;

// 가입 완료 집계에 쓰는 member의 가입 완료 시각 조회다 (#751-R1, #815)
public interface LoadSignupCompletionsPort {
  /** 가입을 마친 회원의 완료 시각 중 [from, toExclusive). 회원당 하나이고 판별할 수 없는 회원은 빠진다 */
  List<Instant> completedBetween(Instant from, Instant toExclusive);
}
