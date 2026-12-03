package com.pawmento.diary.application.port.out;

import java.util.List;
import java.util.Optional;

// 하드 삭제(#155-R6)가 지울 다이어리를 찾고 잠근다
public interface DiaryPurgePort {
  // 삭제에 필요한 값만 담는다. 도메인으로 복원하지 않아, 저장 데이터가 어긋난 옛 다이어리도 지울 수 있다 (#540 리뷰)
  record Target(Long id, Long petId, Long createdBy, Long version) {}

  // 잠금 순서가 매번 같도록 id 오름차순이다
  List<Long> idsWrittenBy(Long memberId);

  List<Long> idsOfPet(Long petId);

  // 행을 잠그고 삭제에 필요한 값만 읽는다. 그 사이 지워졌으면 비어 있다
  Optional<Target> lockForPurge(Long id);
}
