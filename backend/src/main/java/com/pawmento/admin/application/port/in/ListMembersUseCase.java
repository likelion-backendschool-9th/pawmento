package com.pawmento.admin.application.port.in;

public interface ListMembersUseCase {
  /** 기본 조회(#665-R1)와 같은 조회 대상 회원을 최근 가입 순으로 한 페이지 돌려준다 (#748-R4) */
  MemberListResult list(ListMembersQuery query);
}
