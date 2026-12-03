package com.pawmento.member.application.port.out;

// 하드 삭제가 다른 도메인의 기록을 지운다. 하드 삭제 트랜잭션 안에서만 부를 수 있다 (#155-R6, #511)
public interface PurgeMemberRecordsPort {

	// 그 회원이 남긴 작성물을 반려동물과 상관없이 모두 지운다 (계획 6절 2번, #155-S14)
	void deleteWrittenBy(Long memberId);

	// 가족 없는 반려동물의 기록을 작성자와 상관없이 모두 지우고 마지막에 반려동물 행을 지운다 (계획 6절 3번, #155-S20)
	void deletePet(Long petId);

}
