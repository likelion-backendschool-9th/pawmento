package com.pawmento.admin.adapter.out.member;

import com.pawmento.admin.application.port.out.LoadMemberPageForAdminPort;
import com.pawmento.admin.application.port.out.MemberForAdmin;
import com.pawmento.member.application.port.in.AdminMemberResult;
import com.pawmento.member.application.port.in.ListMembersForAdminQuery;
import com.pawmento.member.application.port.in.ListMembersForAdminUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 조회 대상(보관 기한), 정렬과 hasMore 판정은 member 입력 포트가 정한다. 관리자 쪽은 받은 값을 옮기기만 한다 (#748-R4, #959)
@Component
@RequiredArgsConstructor
class MemberListAdapter implements LoadMemberPageForAdminPort {
  private final ListMembersForAdminUseCase members;

  public Page page(Long beforeMemberId, int size) {
    var page = members.list(new ListMembersForAdminQuery(beforeMemberId, size));
    return new Page(page.members().stream().map(MemberListAdapter::toResult).toList(), page.hasMore());
  }

  private static MemberForAdmin toResult(AdminMemberResult member) {
    return new MemberForAdmin(member.memberId(), member.nickname(), member.tag(), member.createdAt(), member.status());
  }
}
