package com.pawmento.family.application.port.in;

import java.util.Optional;

public interface HandOverPetUseCase {

	/** 호출자는 대상 반려동물 행을 잠근 트랜잭션에서 실행한다. */
	Optional<Long> prepareEarliestFamily(Long petId, Long previousOwnerId);

	void clearInvites(Long petId);
}
