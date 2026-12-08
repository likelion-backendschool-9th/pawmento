package com.pawmento.admin.adapter.out.pet;

import com.pawmento.admin.application.port.out.LoadOwnedPetCountPort;
import com.pawmento.pet.application.port.in.ListPetsQuery;
import com.pawmento.pet.application.port.in.ListPetsUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// pet의 목록 포트는 owner_member_id가 그 회원인 반려동물만 돌려준다. 회원 한 명의 반려동물은 적어 목록 개수로 센다.
// 이 포트가 가족 반려동물까지 돌려주게 바뀌면 수만 돌려주는 pet 포트로 바꾼다 (#748 정한 것)
@Component
@RequiredArgsConstructor
class OwnedPetCountAdapter implements LoadOwnedPetCountPort {
  private final ListPetsUseCase pets;

  @Override
  public int ownedPetCount(Long memberId) {
    return pets.list(new ListPetsQuery(memberId)).size();
  }
}
