package com.pawmento.admin.adapter.out.member;

import com.pawmento.admin.application.port.in.MemberLookupResult;
import com.pawmento.admin.application.port.out.LoadMemberForAdminPort;
import com.pawmento.member.application.port.in.AdminMemberResult;
import com.pawmento.member.application.port.in.FindMemberForAdminQuery;
import com.pawmento.member.application.port.in.FindMemberForAdminUseCase;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// 조회 대상(보관 기한)과 상태 판정은 member 입력 포트가 정한다. 관리자 쪽은 받은 값을 옮기기만 한다 (#665, #883)
@Component
@RequiredArgsConstructor
class MemberLookupAdapter implements LoadMemberForAdminPort {
  private final FindMemberForAdminUseCase members;

  public Optional<MemberLookupResult> byId(Long memberId) {
    return members.find(new FindMemberForAdminQuery(memberId, null, null)).map(MemberLookupAdapter::toResult);
  }

  public Optional<MemberLookupResult> byNicknameAndTag(String nickname, String tag) {
    return members.find(new FindMemberForAdminQuery(null, nickname, tag)).map(MemberLookupAdapter::toResult);
  }

  private static MemberLookupResult toResult(AdminMemberResult member) {
    return new MemberLookupResult(member.memberId(), member.nickname(), member.tag(), member.createdAt(), member.status());
  }
}
