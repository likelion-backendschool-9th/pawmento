package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.MemberLookupResult;
import java.time.Instant;

// memberId는 십진 문자열이다. JavaScript 숫자는 2^53을 넘으면 반올림된다 (#665-R1). ownedPetCount는 JSON 정수다 (#748-R1)
record MemberLookupResponse(String memberId, String nickname, String tag, Instant createdAt, String status,
    int ownedPetCount) {
  static MemberLookupResponse from(MemberLookupResult result) {
    return new MemberLookupResponse(String.valueOf(result.memberId()), result.nickname(), result.tag(),
        result.createdAt(), result.status(), result.ownedPetCount());
  }
}
