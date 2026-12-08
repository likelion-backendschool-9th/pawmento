package com.pawmento.admin.application.port.in;

// 관리자 전체 회원 목록 (#748-R4). cursor보다 작은 회원 ID부터 size명을 최근 가입 순으로 읽고, cursor가 없으면 첫 페이지다.
// 형식(cursor 양수, size 1~50)은 컨트롤러가 먼저 확인한다. adminId는 요청한 관리자이며 서비스가 현재 역할을 다시 확인한다
public record ListMembersQuery(Long adminId, Long cursor, int size) {}
