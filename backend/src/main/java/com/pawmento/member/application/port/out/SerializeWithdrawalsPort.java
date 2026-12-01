package com.pawmento.member.application.port.out;

public class SerializeWithdrawalsPort {

	// 탈퇴를 한 번에 하나씩 처리한다. 탈퇴끼리 반려동물을 주고받거나 서로의 가족에서 빠질 때 순서가 엇갈리지 않게 한다 (#155-S7, #155-S19)
	// 부른 트랜잭션이 끝날 때까지 다른 탈퇴는 기다린다
	public interface InnerSerializeWithdrawalsPort {
	
		void waitForTurn();
	}
}
