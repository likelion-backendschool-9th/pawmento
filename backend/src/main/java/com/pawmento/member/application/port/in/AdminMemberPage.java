package com.pawmento.member.application.port.in;

import java.util.List;

// 관리자 회원 목록 한 페이지. hasMore는 마지막 항목 뒤에 더 있는지다 (#959)
public record AdminMemberPage(List<AdminMemberResult> members, boolean hasMore) {
}
