package com.pawmento.pet.application.port.in;

// 회원 하드 삭제(#155-R6, #511)가 부른다. 권한과 남은 기록을 확인하지 않으므로 하드 삭제 트랜잭션 안에서만 부를 수 있다.
// 다른 도메인의 반려동물 기준 정리(다이어리·질문·산책·엽서)를 모두 부른 뒤에 부른다
public interface PurgePetUseCase {

	// 가족 없는 반려동물 행을 지우고 같은 트랜잭션에서 프로필 사진 참조를 푼다. 이미 없으면 아무것도 하지 않는다 (#155-S37, Q9)
	void delete(Long petId);

}
