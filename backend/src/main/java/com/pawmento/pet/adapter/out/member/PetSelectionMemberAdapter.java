package com.pawmento.pet.adapter.out.member;

import com.pawmento.member.application.port.in.CheckMemberWithdrawnUseCase;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import com.pawmento.pet.application.exception.PetAccessDeniedException;
import com.pawmento.pet.application.port.out.LockPetSelectionMemberPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PetSelectionMemberAdapter implements LockPetSelectionMemberPort {
  private final CheckMemberWithdrawnUseCase members;
  private final GetMemberUseCase memberDetails;

  @Override
  public void requireActive(Long memberId) {
    // 회원 → pet → 선택 설정 순서. 탈퇴/하드 삭제·가족 참여와 같은 회원 잠금 경계를 사용한다.
    if (members.lockAndCheckWithdrawn(memberId)) throw new PetAccessDeniedException();
    // 하드 삭제로 회원 행이 없으면 위 검사는 false라 통과한다. 없는 회원의 선택을 만들지 않도록 존재를 확인한다(없으면 MemberNotFoundException)
    memberDetails.get(new GetMemberQuery(memberId));
  }
}
