package com.pawmento.admin.adapter.in.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pawmento.admin.application.port.in.MemberListResult;
import java.time.Instant;
import java.util.List;

// memberId와 nextCursor는 십진 문자열이다. JavaScript 숫자는 2^53을 넘으면 반올림된다 (#748-R4).
// 항목은 기본 조회 응답(#665-R1)과 같은 필드이고, 마지막 페이지의 nextCursor는 null로 보낸다
record MemberListResponse(List<Item> items, @JsonInclude(JsonInclude.Include.ALWAYS) String nextCursor) {

  static MemberListResponse from(MemberListResult result) {
    return new MemberListResponse(result.items().stream().map(Item::from).toList(),
        result.nextCursor() == null ? null : result.nextCursor().toString());
  }

  record Item(String memberId, String nickname, String tag, Instant createdAt, String status) {
    static Item from(MemberListResult.Item item) {
      return new Item(String.valueOf(item.memberId()), item.nickname(), item.tag(), item.createdAt(), item.status());
    }
  }
}
