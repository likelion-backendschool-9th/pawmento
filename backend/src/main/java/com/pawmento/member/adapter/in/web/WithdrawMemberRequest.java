package com.pawmento.member.adapter.in.web;

import java.util.List;

import jakarta.validation.constraints.NotNull;

// 탈퇴 전 본인 확인. 비밀번호가 있는 회원은 password, 소셜로만 가입한 회원은 email을 보낸다 (#155-S27)
// transfers: [{"petId":1,"toMemberId":7}] 소유한 반려동물을 넘겨받을 가족. 없으면 자동으로 이어받는다 (#155-S4)
// memberId: 탈퇴 창을 연 회원. 다른 탭에서 계정이 바뀌었으면 로그인 회원과 달라 거절한다 (#155-S27, #798 리뷰)
record WithdrawMemberRequest(@NotNull Long memberId, String password, String email, List<Transfer> transfers) {

	record Transfer(Long petId, Long toMemberId) {
	}
}
