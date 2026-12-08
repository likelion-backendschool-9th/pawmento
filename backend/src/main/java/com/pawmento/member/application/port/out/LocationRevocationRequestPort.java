package com.pawmento.member.application.port.out;

import java.util.Optional;
import java.util.UUID;

// 회원 행을 잠근 뒤 부른다. 같은 회원의 철회와 같은 줄에 서므로 같은 요청 ID의 기록은 하나만 생긴다 (#956-R6)
public interface LocationRevocationRequestPort {

	Optional<LocationRevocationRequest> find(UUID requestId);

	void save(LocationRevocationRequest request);
}
