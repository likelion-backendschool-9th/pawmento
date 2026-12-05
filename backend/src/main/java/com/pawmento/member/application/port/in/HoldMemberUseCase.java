package com.pawmento.member.application.port.in;

// 부르는 트랜잭션이 끝날 때까지 그 회원이 하드 삭제되지 않게 회원 행을 공유 잠금으로 잡는다.
// 이미 지워진 회원이면 아무것도 하지 않는다. 다른 도메인이 그 회원의 데이터를 옮겨 적을 때 쓴다 (#583)
public interface HoldMemberUseCase {
	void hold(HoldMemberCommand command);
}
