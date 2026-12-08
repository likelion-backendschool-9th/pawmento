package com.pawmento.map.application.port.in;

/**
 * 반려동물 모드를 바꾸기 전에 pet이 부른다 (#979-R2).
 * 산책 시작·좌표 저장과 같은 반려동물 산책 잠금을 잡고, 진행 중인 산책(일시정지 포함)이 있는지 알려 준다.
 * 잠금은 호출한 트랜잭션이 끝날 때까지 유지되므로, 모드 변경 트랜잭션 안에서만 부른다.
 */
public interface LockPetOpenWalkUseCase {

	boolean lockAndHasOpenWalk(Long petId);

}
