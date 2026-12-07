package com.pawmento.member.application.port.in;

import java.util.Optional;

// 조회 대상(탈퇴하지 않았거나 보관 기한 안의 탈퇴 회원)만 돌려준다. 그 밖은 비어 있다.
// 권한은 보지 않는다. 관리자 쪽이 부르기 전에 지금 ADMIN 역할을 확인한다 (#665, #883)
public interface FindMemberForAdminUseCase {

	Optional<AdminMemberResult> find(FindMemberForAdminQuery query);
}
