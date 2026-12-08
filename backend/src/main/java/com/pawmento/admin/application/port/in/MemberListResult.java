package com.pawmento.admin.application.port.in;

import java.time.Instant;
import java.util.List;

// 관리자 전체 회원 목록 한 페이지 (#748-R4). 항목은 기본 조회와 같은 필드이고 소유 수·신고 이력은 담지 않는다.
// nextCursor는 뒤에 더 있을 때만 마지막 항목의 회원 ID이고, 마지막 페이지와 빈 목록은 null이다
public record MemberListResult(List<Item> items, Long nextCursor) {

  // status는 ACTIVE·WITHDRAWN
  public record Item(Long memberId, String nickname, String tag, Instant createdAt, String status) {}
}
