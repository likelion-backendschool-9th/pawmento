package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.FindFirstDiaryTimesQuery;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesResult;
import com.pawmento.diary.application.port.in.FindFirstDiaryTimesUseCase;
import com.pawmento.diary.application.port.out.LoadFirstDiaryTimesPort;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FindFirstDiaryTimesService implements FindFirstDiaryTimesUseCase {
  private final LoadFirstDiaryTimesPort times;

  @Override
  @Transactional(readOnly = true)
  public FindFirstDiaryTimesResult find(FindFirstDiaryTimesQuery query) {
    if (query.memberIds().isEmpty()) return new FindFirstDiaryTimesResult(List.of());
    return new FindFirstDiaryTimesResult(
        times.firstCreatedAt(query.memberIds()).entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .map(entry -> new FindFirstDiaryTimesResult.Author(entry.getKey(), entry.getValue()))
            .toList());
  }
}
