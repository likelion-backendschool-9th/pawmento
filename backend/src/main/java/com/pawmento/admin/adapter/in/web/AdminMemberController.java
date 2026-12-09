package com.pawmento.admin.adapter.in.web;

import com.pawmento.admin.application.exception.SuspensionNoticeInDoubtException;
import com.pawmento.admin.application.port.in.ListMembersUseCase;
import com.pawmento.admin.application.port.in.LookupMemberUseCase;
import com.pawmento.admin.application.port.in.ManageMemberSuspensionUseCase;
import com.pawmento.global.security.LoginMember;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/admin/members")
@RequiredArgsConstructor
class AdminMemberController {
  private final LookupMemberUseCase lookup;
  private final ListMembersUseCase list;
  private final ManageMemberSuspensionUseCase suspensions;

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

  // 기간 정지 (#1017-R1). 회원 ID는 기본 조회와 같은 이유로 본문으로 받는다. 정지 스위치가 꺼져 있으면 409다
  @PostMapping(path = "/suspensions", consumes = MediaType.APPLICATION_JSON_VALUE)
  @ResponseStatus(HttpStatus.CREATED)
  SuspendMemberResponse suspend(@LoginMember Long member, @Valid @RequestBody SuspendMemberRequest request) {
    return SuspendMemberResponse.from(suspensions.suspend(request.toCommand(member)));
  }

  // 정지 해제 (#1017-R2)
  @PostMapping(path = "/suspensions/lift", consumes = MediaType.APPLICATION_JSON_VALUE)
  MemberSuspensionResponse lift(@LoginMember Long member, @Valid @RequestBody LiftMemberSuspensionRequest request) {
    return MemberSuspensionResponse.from(suspensions.lift(request.toCommand(member)));
  }

  // 지금 정지와 이력 (#1017-R4)
  @PostMapping(path = "/suspensions/history", consumes = MediaType.APPLICATION_JSON_VALUE)
  MemberSuspensionHistoryResponse history(@LoginMember Long member,
      @Valid @RequestBody MemberSuspensionHistoryRequest request) {
    return MemberSuspensionHistoryResponse.from(suspensions.history(request.toQuery(member)));
  }

  // 정지 안내 메일 다시 보내기 (#1017-R7)
  @PostMapping(path = "/suspensions/notice", consumes = MediaType.APPLICATION_JSON_VALUE)
  SuspensionNoticeResponse resendNotice(@LoginMember Long member,
      @Valid @RequestBody ResendSuspensionNoticeRequest request) {
    return SuspensionNoticeResponse.from(suspensions.resendNotice(request.toCommand(member)));
  }

  // 결과를 모르는 메일은 다른 409와 구분해 화면이 중복 가능성을 알리고 resendInDoubt로 다시 묻게 한다 (#1017-R7, PR #1040 리뷰)
  @ExceptionHandler(SuspensionNoticeInDoubtException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  NoticeBlocked noticeInDoubt(SuspensionNoticeInDoubtException error) {
    return new NoticeBlocked("SUSPENSION_NOTICE_IN_DOUBT", error.getMessage());
  }

  record NoticeBlocked(String code, String message) {
  }
}
