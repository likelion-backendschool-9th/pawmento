package com.pawmento.member.application.port.out;

import java.util.List;

import com.pawmento.member.application.port.in.WithdrawMemberCommand;

// 탈퇴할 때 소유한 반려동물을 가족에게 넘긴다. 가족·소유 규칙은 family가 안다 (#155-R2)
public interface HandOverOwnedPetsPort {
	void handOver(Long memberId, List<WithdrawMemberCommand.PetTransfer> transfers);
}
