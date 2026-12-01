package com.pawmento.family.application.port.in;

import java.util.List;

// 탈퇴하는 소유주와, 반려동물마다 고른 받을 가족. 고르지 않은 반려동물은 가장 먼저 가족이 된 회원이 이어받는다 (#155-R2)
public record HandOverPetsOnWithdrawalCommand(Long memberId, List<Transfer> transfers) {

	public record Transfer(Long petId, Long toMemberId) {
	}
}
