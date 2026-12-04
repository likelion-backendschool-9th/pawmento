package com.pawmento.pet.domain;

/** 회원의 기본 진입 설정. 이 ID 자체는 반려동물 접근 권한을 부여하지 않는다. */
public record PetSelection(Long petId, long version) {
  public static PetSelection empty() { return new PetSelection(null, 0); }

  public boolean hasVersion(long expected) { return version == expected; }
}
