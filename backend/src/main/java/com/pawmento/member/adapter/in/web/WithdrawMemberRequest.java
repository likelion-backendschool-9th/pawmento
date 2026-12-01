package com.pawmento.member.adapter.in.web;

import java.util.List;

// 탈퇴 전 본인 확인. 비밀번호가 있는 회원은 password, 소셜로만 가입한 회원은 email을 보낸다 (#155-S27)
// transfers: [{"petId":1,"toMemberId":7}] 소유한 반려동물을 넘겨받을 가족. 없으면 자동으로 이어받는다 (#155-S4)
record WithdrawMemberRequest(String password, String email, List<Transfer> transfers) {

	record Transfer(Long petId, Long toMemberId) {
	}
}
