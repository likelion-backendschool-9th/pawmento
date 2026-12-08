package com.pawmento.postcard.adapter.out.member;

import com.pawmento.member.application.exception.MemberNotFoundException;
import com.pawmento.member.application.port.in.GetMemberQuery;
import com.pawmento.member.application.port.in.GetMemberUseCase;
import com.pawmento.postcard.application.port.out.CheckPostcardAdminPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class PostcardAdminAdapter implements CheckPostcardAdminPort {
  private final GetMemberUseCase members;

  @Override
  public boolean isAdmin(Long memberId) {
    try {
      return "ADMIN".equals(members.get(new GetMemberQuery(memberId)).role());
    } catch (MemberNotFoundException missing) {
      return false;
    }
  }
}
