package com.pawmento.member.application.port.in;

// PROCESSING인 위치 동의 전체 철회 작업을 돌며 다이어리·사진·산책·확인자료를 지운다.
// 모든 담당이 끝난 작업만 COMPLETED로 바꾸고, 그렇게 바꾼 작업 수를 돌려준다 (#775)
public interface ProcessLocationRevocationsUseCase {

	int processPending();
}
