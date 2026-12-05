package com.pawmento.garden.application.service;

import com.pawmento.garden.application.port.in.*;
import com.pawmento.garden.application.port.out.*;
import com.pawmento.garden.domain.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

// 다이어리와 질문 답변을 한 후보 목록에 모아 하나하나 같은 확률로 고른다. 저장소를 두지 않고 diary·question 입력 포트만 부른다
// 두 도메인의 조회는 각자의 트랜잭션에서 하므로 이 서비스는 트랜잭션을 열지 않는다 (#692-R4)
@Service
@RequiredArgsConstructor
public class GetRandomGardenMemoryService implements GetRandomGardenMemoryUseCase {
  private final LoadDiaryMemoryIdsPort diaryIds;
  private final LoadQuestionAnswerMemoryIdsPort answerIds;
  private final LoadDiaryMemoryPort diaries;
  private final LoadQuestionAnswerMemoryPort answers;
  private final PickRandomIndexPort random;

  @Override
  public GetRandomGardenMemoryResult get(GetRandomGardenMemoryQuery query) {
    var excluded =
        query.excludeType() == null
            ? null
            : new GardenMemoryCandidate(
                GardenMemoryType.valueOf(query.excludeType()), query.excludeId());
    int candidates = 0;
    // 후보를 센 뒤 고른 기억이 그 사이에 지워졌으면 후보를 한 번 다시 읽어 고른다
    for (int attempt = 0; attempt < 2; attempt++) {
      var all = candidates(query);
      candidates = all.size();
      if (all.isEmpty()) break;
      var pool = all;
      if (excluded != null && all.size() > 1 && all.contains(excluded)) {
        pool = new ArrayList<>(all);
        pool.remove(excluded);
      }
      var memory = load(query, pool.get(random.pick(pool.size())));
      if (memory.isPresent()) return new GetRandomGardenMemoryResult(candidates, result(memory.get()));
    }
    return new GetRandomGardenMemoryResult(candidates, null);
  }

  // 다이어리 다음에 답변을 둔다. 각 목록은 id 오름차순이라 같은 데이터면 순번이 같은 후보를 가리킨다
  private List<GardenMemoryCandidate> candidates(GetRandomGardenMemoryQuery query) {
    var all = new ArrayList<GardenMemoryCandidate>();
    for (Long id : diaryIds.diaryIds(query.memberId(), query.petId()))
      all.add(new GardenMemoryCandidate(GardenMemoryType.DIARY, id));
    for (Long id : answerIds.answerIds(query.memberId(), query.petId()))
      all.add(new GardenMemoryCandidate(GardenMemoryType.QUESTION_ANSWER, id));
    return all;
  }

  private Optional<GardenMemory> load(
      GetRandomGardenMemoryQuery query, GardenMemoryCandidate candidate) {
    return switch (candidate.type()) {
      case DIARY -> diaries.diary(query.memberId(), query.petId(), candidate.id());
      case QUESTION_ANSWER -> answers.answer(query.memberId(), query.petId(), candidate.id());
    };
  }

  private static GetRandomGardenMemoryResult.Memory result(GardenMemory m) {
    return new GetRandomGardenMemoryResult.Memory(
        m.type().name(),
        m.id(),
        m.mode(),
        m.title(),
        m.excerpt(),
        m.authorName(),
        m.date(),
        m.thumbnailAssetId(),
        m.hasAudio());
  }
}
