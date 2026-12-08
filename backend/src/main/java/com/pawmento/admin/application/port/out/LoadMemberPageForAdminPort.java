package com.pawmento.admin.application.port.out;

import java.util.List;

// 관리자 전체 회원 목록에 쓰는 member 조회다 (#748-R4, #959)
public interface LoadMemberPageForAdminPort {
  /**
   * 탈퇴하지 않았거나 보관 기한 안의 탈퇴 회원을 회원 ID 내림차순으로, beforeMemberId보다 작은 것부터 size명 돌려준다.
   * beforeMemberId가 null이면 첫 페이지다. 보관 기한과 상태 판정은 member가 한다
   */
  Page page(Long beforeMemberId, int size);

  record Page(List<MemberForAdmin> members, boolean hasMore) {}
}
