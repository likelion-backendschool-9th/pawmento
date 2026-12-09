package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.MemberSuspensionHistoryResult;
import java.util.List;

// active는 지금 정지(없으면 null), items는 최근 정지부터 50건이다 (#1017-R4)
record MemberSuspensionHistoryResponse(MemberSuspensionResponse active, List<MemberSuspensionResponse> items) {
  static MemberSuspensionHistoryResponse from(MemberSuspensionHistoryResult result) {
    return new MemberSuspensionHistoryResponse(MemberSuspensionResponse.from(result.active()),
        result.items().stream().map(MemberSuspensionResponse::from).toList());
  }
}
