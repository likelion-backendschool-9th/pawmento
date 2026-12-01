package com.pawmento.family.application.port.in;

// 탈퇴하는 회원이 소유한 반려동물을 가족에게 넘긴다. #133의 소유주 이전과 달리 이전 소유주를 구성원으로 남기지 않는다 (#155-R2)
public interface HandOverPetsOnWithdrawalUseCase {
	void handOver(HandOverPetsOnWithdrawalCommand command);
}
