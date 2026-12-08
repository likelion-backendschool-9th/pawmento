package com.pawmento.member.application.port.in;

// 조회 대상(탈퇴하지 않았거나 보관 기한 안의 탈퇴 회원)만 memberId 내림차순으로 돌려준다. 한 명 찾기(#883)와 같은 대상이다.
// 권한은 보지 않는다. 관리자 쪽이 부르기 전에 지금 ADMIN 역할을 확인한다 (#748-R4, #959)
public interface ListMembersForAdminUseCase {

	AdminMemberPage list(ListMembersForAdminQuery query);
}
