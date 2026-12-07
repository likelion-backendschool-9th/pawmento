package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.port.in.LookupMemberUseCase;
import com.pawmento.global.security.LoginMember;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/admin/members")
@RequiredArgsConstructor
class AdminMemberController {
  private final LookupMemberUseCase lookup;

  // 회원 기본 조회 (#665-R1). 읽기 전용이지만 회원 식별자가 주소와 nginx 로그에 남지 않게 POST 본문으로 받는다.
  // 일반 회원은 보안 설정의 /admin/** 역할 검사가 403으로 막고, 서비스가 현재 DB 역할을 다시 확인한다
  @PostMapping(path = "/lookup", consumes = MediaType.APPLICATION_JSON_VALUE)
  MemberLookupResponse lookup(@LoginMember Long member, @RequestBody JsonNode body) {
    return MemberLookupResponse.from(lookup.lookup(MemberLookupRequest.parse(member, body)));
  }
}
