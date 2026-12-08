package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.ListMembersUseCase;
import com.pawmento.admin.application.port.in.LookupMemberUseCase;
import com.pawmento.global.security.LoginMember;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/members")
@RequiredArgsConstructor
class AdminMemberController {
  private final LookupMemberUseCase lookup;
  private final ListMembersUseCase list;

  // 회원 기본 조회 (#665-R1). 읽기 전용이지만 회원 식별자가 주소와 nginx 로그에 남지 않게 POST 본문으로 받는다.
  // 일반 회원은 보안 설정의 /admin/** 역할 검사가 403으로 막고, 서비스가 현재 DB 역할을 다시 확인한다
  @PostMapping(path = "/lookup", consumes = MediaType.APPLICATION_JSON_VALUE)
  MemberLookupResponse lookup(@LoginMember Long member, @Valid @RequestBody LookupMemberRequest request) {
    return MemberLookupResponse.from(lookup.lookup(request.toQuery(member)));
  }

  // 전체 회원 목록 (#748-R4). 커서가 회원 ID라 기본 조회와 같은 이유로 POST 본문으로 받는다
  @PostMapping(path = "/list", consumes = MediaType.APPLICATION_JSON_VALUE)
  MemberListResponse list(@LoginMember Long member, @Valid @RequestBody ListMembersRequest request) {
    return MemberListResponse.from(list.list(request.toQuery(member)));
  }
}
