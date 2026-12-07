package com.pawmento.member.application.port.out;

// 철회 작업이 아직 처리 중인지 확인한다. 파기 담당은 대상 하나를 지우는 트랜잭션 안에서 먼저 부르고, false면 더 지우지 않는다.
// 회원 행을 공유 잠금으로 읽으므로, 이 트랜잭션이 끝날 때까지 재동의(회원 행 배타 잠금)가 기다린다. 그래서 다른 처리기가 이 작업을
// 먼저 끝내고 회원이 재동의한 뒤에는 늦게 돈 처리기가 새로 저장한 위치를 지우지 않는다 (#597-S5, #875 리뷰)
@FunctionalInterface
public interface LocationRevocationGuard {

	boolean stillProcessing();
}
