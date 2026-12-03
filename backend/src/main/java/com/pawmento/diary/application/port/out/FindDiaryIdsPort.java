package com.pawmento.diary.application.port.out;

import java.util.List;

// 하드 삭제가 지울 다이어리 id를 찾는다. 잠금 순서가 매번 같도록 id 오름차순이다 (#155-R6)
public interface FindDiaryIdsPort {
  List<Long> idsWrittenBy(Long memberId);

  List<Long> idsOfPet(Long petId);
}
