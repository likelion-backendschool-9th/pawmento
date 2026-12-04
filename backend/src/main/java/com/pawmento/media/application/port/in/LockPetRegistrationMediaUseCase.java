package com.pawmento.media.application.port.in;

public interface LockPetRegistrationMediaUseCase {

  /** 이미 소비된 자산이면 연결 결과를 반환하고, 미소비 자산이면 등록 가능한 상태인지 확인한다. */
  LockPetRegistrationMediaResult lock(LockPetRegistrationMediaCommand command);
}
