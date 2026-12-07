package com.pawmento.diary.application.port.out;

import java.util.Collection;
import java.util.Set;

// 위치 동의 전체 철회를 처리 중(PROCESSING)인 작성자. 파기가 끝나기 전에도 이 작성자의 위치는 누구에게도 보여 주지 않는다 (#597 경합 5, #776)
public interface LoadRevokingDiaryAuthorsPort {
  Set<Long> findRevoking(Collection<Long> memberIds);
}
