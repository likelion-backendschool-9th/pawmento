package com.pawmento.media.application.port.out;

import com.pawmento.media.domain.MediaLocationCandidate;
import java.util.Optional;

public interface StoreMediaLocationPort {
  // 자산 잠금·작업 토큰·현재 동의를 검사한 트랜잭션에서만 사용한다.
  void replace(Long assetId, Optional<MediaLocationCandidate> candidate);
}
