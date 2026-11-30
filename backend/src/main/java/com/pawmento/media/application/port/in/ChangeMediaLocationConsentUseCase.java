package com.pawmento.media.application.port.in;

/** diary 조정 트랜잭션 전후 단계. 공개 미디어 철회 API는 두지 않는다. */
public interface ChangeMediaLocationConsentUseCase {
  void requireOwner(ChangeMediaLocationConsentCommand command);

  boolean revoke(ChangeMediaLocationConsentCommand command);

  void cancelAfterCommit(ChangeMediaLocationConsentCommand command);
}
