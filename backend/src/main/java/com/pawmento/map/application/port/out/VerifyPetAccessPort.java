package com.pawmento.map.application.port.out;

public interface VerifyPetAccessPort {

	/**
	 * 요청한 회원이 그 반려동물의 보호자나 현재 가족인지 확인한다 (#1121). 반려동물이 없거나 둘 다 아니면 예외를 던진다.
	 * 반려동물의 존재와 접근은 pet 도메인이 판단하고, 지도는 그 결과만 받는다.
	 */
	void requireAccess(Long memberId, Long petId);

	/**
	 * 반려동물이 산책을 기록할 수 있는 모드인지 확인한다. 기억의 정원이면 예외를 던진다 (#979-S7).
	 * 모드 변경과 엇갈리지 않도록 반려동물 산책 잠금을 잡은 뒤에 부른다. 잠금 뒤에 읽어야 먼저 커밋된 모드를 본다.
	 * 조회·끝내기·삭제에는 부르지 않는다. 일반 모드 때 남긴 산책은 정원에서도 본다 (#979-S8)
	 */
	void requireWalkable(Long petId);

}
