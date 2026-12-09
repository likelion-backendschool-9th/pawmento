package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 다이어리 상세·목록의 읽기 부분. 가족 위치 확인자료는 이 트랜잭션이 끝난 뒤 서비스가 남긴다 (#510-S6)
@Component
@RequiredArgsConstructor
class DiaryEntryReader {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryPort load;
  private final LoadDiaryEntriesPort entries;
  private final CountDiaryEntriesPort counts;
  private final DiaryResults results;

  // 위치 본문과 계정 제공 근거도 같은 스냅샷에서 읽는다.
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  GetDiaryEntryResult one(GetDiaryEntryQuery c) {
    access.requireAccess(c.memberId(), c.petId());
    return results.one(DiaryEntryAccess.load(load, c.petId(), c.diaryId()), c.memberId());
  }

  // 목록과 전체 개수를 같은 시점으로 읽는다. 이미 열린 트랜잭션 안에서는 격리 수준이 무시되므로 새로 연다
  @Transactional(
      readOnly = true,
      isolation = Isolation.REPEATABLE_READ,
      propagation = Propagation.REQUIRES_NEW)
  ListDiaryEntriesResult page(ListDiaryEntriesQuery query) {
    access.requireAccess(query.memberId(), query.petId());
    var filter = query.filter();
    var result = entries.entries(query.petId(), filter);
    long total = counts.count(query.petId(), filter);
    long pages = total / filter.size() + (total % filter.size() == 0 ? 0 : 1);
    return new ListDiaryEntriesResult(
        results.many(query.petId(), result, query.memberId()),
        filter.page(),
        filter.size(),
        total,
        pages);
  }
}
