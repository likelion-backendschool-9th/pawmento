package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ListDiaryEntriesService implements ListDiaryEntriesUseCase {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntriesPort entries;
  private final CountDiaryEntriesPort counts;
  private final DiaryResults results;
  private final DiaryFamilyViews familyViews;
  private final TransactionTemplate readOnly;

  // 목록과 전체 개수를 같은 시점으로 읽는다(REPEATABLE_READ). 이미 열린 트랜잭션 안에서는 격리 수준이 무시되므로
  // 새로 연다(REQUIRES_NEW). 공용 TransactionTemplate 빈을 바꾸지 않도록 이 서비스의 템플릿을 따로 만든다
  ListDiaryEntriesService(
      CheckDiaryPetAccessPort access,
      LoadDiaryEntriesPort entries,
      CountDiaryEntriesPort counts,
      DiaryResults results,
      DiaryFamilyViews familyViews,
      PlatformTransactionManager transactionManager) {
    this.access = access;
    this.entries = entries;
    this.counts = counts;
    this.results = results;
    this.familyViews = familyViews;
    this.readOnly = new TransactionTemplate(transactionManager);
    this.readOnly.setReadOnly(true);
    this.readOnly.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
    this.readOnly.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
  }

  // 조회는 위 트랜잭션으로 끝내고, 그 뒤 응답 전에 다른 가족의 위치를 보여 준 사실을 남긴다 (#510-R3, #510-S6)
  @Override
  public ListDiaryEntriesResult list(ListDiaryEntriesQuery query) {
    var listed =
        readOnly.execute(
            status -> {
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
            });
    familyViews.record(query.memberId(), listed.items());
    return listed;
  }
}
