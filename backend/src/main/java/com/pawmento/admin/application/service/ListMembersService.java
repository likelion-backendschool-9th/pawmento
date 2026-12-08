package com.pawmento.admin.application.service;

import com.pawmento.admin.application.port.in.ListMembersQuery;
import com.pawmento.admin.application.port.in.ListMembersUseCase;
import com.pawmento.admin.application.port.in.MemberListResult;
import com.pawmento.admin.application.port.out.CheckAdminAccessPort;
import com.pawmento.admin.application.port.out.LoadMemberPageForAdminPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListMembersService implements ListMembersUseCase {
  private final CheckAdminAccessPort access;
  private final LoadMemberPageForAdminPort members;

  // 요청마다 현재 DB 역할로 관리자인지 확인한 뒤 읽는다 (#748-R4, #645-R5). 소유 수·신고 이력은 행마다 읽지 않는다
  @Override
  @Transactional(readOnly = true)
  public MemberListResult list(ListMembersQuery query) {
    access.requireAdmin(query.adminId());
    var page = members.page(query.cursor(), query.size());
    var items = page.members().stream()
        .map(member -> new MemberListResult.Item(member.memberId(), member.nickname(), member.tag(),
            member.createdAt(), member.status()))
        .toList();
    Long nextCursor = page.hasMore() && !items.isEmpty() ? items.getLast().memberId() : null;
    return new MemberListResult(items, nextCursor);
  }
}
