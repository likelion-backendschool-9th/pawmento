package com.pawmento.garden.adapter.out.diary;

import com.pawmento.diary.application.port.in.GetDiaryMemoryQuery;
import com.pawmento.diary.application.port.in.GetDiaryMemoryUseCase;
import com.pawmento.diary.application.port.in.ListDiaryMemoryIdsQuery;
import com.pawmento.diary.application.port.in.ListDiaryMemoryIdsUseCase;
import com.pawmento.garden.application.port.out.LoadDiaryMemoryIdsPort;
import com.pawmento.garden.application.port.out.LoadDiaryMemoryPort;
import com.pawmento.garden.domain.GardenMemory;
import com.pawmento.garden.domain.GardenMemoryAttachment;
import com.pawmento.garden.domain.GardenMemoryType;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

// diary의 입력 포트만 부른다. 가족 접근 확인과 거절은 diary가 다이어리 목록과 같게 한다
@Component
@RequiredArgsConstructor
class GardenDiaryMemoryAdapter implements LoadDiaryMemoryIdsPort, LoadDiaryMemoryPort {
  private final ListDiaryMemoryIdsUseCase ids;
  private final GetDiaryMemoryUseCase memories;

  @Override
  public List<Long> diaryIds(Long memberId, Long petId) {
    return ids.list(new ListDiaryMemoryIdsQuery(memberId, petId)).diaryIds();
  }

  @Override
  public Optional<GardenMemory> diary(Long memberId, Long petId, Long diaryId) {
    return memories
        .get(new GetDiaryMemoryQuery(memberId, petId, diaryId))
        .map(
            d ->
                GardenMemory.of(
                    GardenMemoryType.DIARY,
                    d.diaryId(),
                    null,
                    d.title(),
                    d.content(),
                    d.authorName(),
                    d.recordedDate(),
                    d.attachments().stream()
                        .map(
                            m ->
                                new GardenMemoryAttachment(m.assetId(), m.type(), m.thumbnail()))
                        .toList()));
  }
}
