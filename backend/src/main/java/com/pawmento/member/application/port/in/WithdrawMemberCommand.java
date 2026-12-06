package com.pawmento.member.application.port.in;

import java.util.List;

// password는 비밀번호가 있는 회원, email은 소셜로만 가입한 회원의 본인 확인 값이다 (#155-S27)
// transfers는 소유한 반려동물마다 넘겨받을 가족이다. 비어 있으면 가장 먼저 가족이 된 회원이 이어받는다 (#155-R2)
// confirmedMemberId는 화면이 본인 확인을 받은 회원이다. 로그인 회원(memberId)과 다르면 탈퇴하지 않는다 (#155-S27)
public record WithdrawMemberCommand(Long memberId, Long confirmedMemberId, String password, String email,
		List<PetTransfer> transfers) {

	public record PetTransfer(Long petId, Long toMemberId) {
	}

	public WithdrawMemberCommand {
		transfers = transfers == null ? List.of() : transfers;
	}
}
