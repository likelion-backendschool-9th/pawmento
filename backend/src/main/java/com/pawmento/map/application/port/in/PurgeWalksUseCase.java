package com.pawmento.map.application.port.in;

// 회원 하드 삭제(#155-R6, #511)와 위치정보 동의 철회(#506-S16)가 부른다.
// 권한을 확인하지 않으므로 그 두 트랜잭션 안에서만 부를 수 있다.
// 다이어리 위치(지도 핀)는 diary가 다이어리를 지울 때 함께 지우므로 여기서는 산책과 좌표만 지운다
public interface PurgeWalksUseCase {

	// 그 회원이 한 산책과 좌표를 반려동물과 상관없이 모두 지운다 (#155-S14)
	void deleteWrittenBy(Long memberId);

	// 가족 없는 반려동물의 산책과 좌표를 한 사람과 상관없이 모두 지운다 (#155-S20)
	void deleteOfPet(Long petId);

}
