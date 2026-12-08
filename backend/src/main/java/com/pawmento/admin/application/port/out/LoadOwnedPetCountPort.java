package com.pawmento.admin.application.port.out;

// 관리자 회원 조회에 보이는 직접 소유한 반려동물 수다 (#748-R1). 가족으로만 참여한 반려동물은 세지 않는다
public interface LoadOwnedPetCountPort {
  int ownedPetCount(Long memberId);
}
