package com.pawmento.admin.application.port.in;

// 관리자 회원 기본 조회 (#665-R1). memberId 또는 (nickname, tag) 중 하나이고 형식은 컨트롤러가 먼저 확인한다.
// adminId는 요청한 관리자이며 서비스가 현재 역할을 다시 확인한다
public record LookupMemberQuery(Long adminId, Long memberId, String nickname, String tag) {}
