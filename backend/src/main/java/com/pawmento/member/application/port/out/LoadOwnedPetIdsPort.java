package com.pawmento.member.application.port.out;

import java.util.List;

public interface LoadOwnedPetIdsPort {

	List<Long> ownedPetIds(Long memberId);

}
