package com.pawmento.family.application.port.in;

public interface PreparePetSuccessionUseCase {

	/** 호출자는 대상 반려동물 행을 잠근 트랜잭션에서 실행한다. */
	PreparePetSuccessionResult prepare(PreparePetSuccessionCommand command);
}
