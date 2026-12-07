package com.pawmento.admin.application.port.in;

public interface LookupMemberUseCase {
  /** 조회 대상이 없으면 찾을 수 없음으로 거절한다 (#665-R1) */
  MemberLookupResult lookup(LookupMemberQuery query);
}
