package com.pawmento.diary.application.port.in;

public interface IssueDiaryLocationWriteProofUseCase {
  boolean accountBased();

  Proof issue(Long memberId, Long petId);

  record Proof(boolean accountBased, String memberId, String token) {}
}
