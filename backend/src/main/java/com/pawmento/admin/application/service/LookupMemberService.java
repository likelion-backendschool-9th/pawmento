package com.pawmento.admin.application.service;

import com.pawmento.admin.application.exception.LookupMemberNotFoundException;
import com.pawmento.admin.application.port.in.LookupMemberQuery;
import com.pawmento.admin.application.port.in.LookupMemberUseCase;
import com.pawmento.admin.application.port.in.MemberLookupResult;
import com.pawmento.admin.application.port.out.CheckAdminAccessPort;
import com.pawmento.admin.application.port.out.LoadMemberForAdminPort;
import com.pawmento.admin.application.port.out.LoadOwnedPetCountPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class LookupMemberService implements LookupMemberUseCase {
  private final CheckAdminAccessPort access;
  private final LoadMemberForAdminPort members;
  private final LoadOwnedPetCountPort ownedPets;

  // 요청마다 현재 DB 역할로 관리자인지 확인한 뒤 조회한다 (#665-R1, #645-R5). 회원 ID와 닉네임·태그의 조회 대상 기준은 같다.
  // 소유 수는 회원을 찾은 뒤에만 센다 (#748-R1)
  @Override
  @Transactional(readOnly = true)
  public MemberLookupResult lookup(LookupMemberQuery query) {
    access.requireAdmin(query.adminId());
    var member = (query.memberId() != null
        ? members.byId(query.memberId())
        : members.byNicknameAndTag(query.nickname(), query.tag()))
        .orElseThrow(LookupMemberNotFoundException::new);
    return new MemberLookupResult(member.memberId(), member.nickname(), member.tag(), member.createdAt(),
        member.status(), ownedPets.ownedPetCount(member.memberId()));
  }
}
