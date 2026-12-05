package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class GetDiaryEntryService implements GetDiaryEntryUseCase {
  private final CheckDiaryPetAccessPort access;
  private final LoadDiaryEntryPort load;
  private final DiaryResults results;
  private final DiaryFamilyViews familyViews;
  private final TransactionTemplate readOnly;

  // 공용 TransactionTemplate 빈을 읽기 전용으로 바꾸면 다른 서비스도 바뀌므로 이 서비스의 템플릿을 따로 만든다
  GetDiaryEntryService(
      CheckDiaryPetAccessPort access,
      LoadDiaryEntryPort load,
      DiaryResults results,
      DiaryFamilyViews familyViews,
      PlatformTransactionManager transactionManager) {
    this.access = access;
    this.load = load;
    this.results = results;
    this.familyViews = familyViews;
    this.readOnly = new TransactionTemplate(transactionManager);
    this.readOnly.setReadOnly(true);
  }

  // 조회는 읽기 전용 트랜잭션으로 끝내고, 그 뒤 응답 전에 다른 가족의 위치를 보여 준 사실을 남긴다.
  // 읽기 트랜잭션 안에서 남기면 커넥션을 하나 더 쥔다 (#510-R3, #510-S6)
  @Override
  public GetDiaryEntryResult get(GetDiaryEntryQuery c) {
    var result =
        readOnly.execute(
            status -> {
              access.requireAccess(c.memberId(), c.petId());
              return results.one(DiaryEntryAccess.load(load, c.petId(), c.diaryId()), c.memberId());
            });
    familyViews.record(c.memberId(), List.of(result));
    return result;
  }
}
