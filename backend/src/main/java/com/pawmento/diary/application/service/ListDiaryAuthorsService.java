package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.ListDiaryAuthorsQuery;
import com.pawmento.diary.application.port.in.ListDiaryAuthorsResult;
import com.pawmento.diary.application.port.in.ListDiaryAuthorsUseCase;
import com.pawmento.diary.application.port.out.LoadDiaryAuthorsPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ListDiaryAuthorsService implements ListDiaryAuthorsUseCase {
  private final LoadDiaryAuthorsPort authors;

  @Override
  @Transactional(readOnly = true)
  public ListDiaryAuthorsResult list(ListDiaryAuthorsQuery query) {
    return new ListDiaryAuthorsResult(
        authors.authorsCreatedBetween(query.from(), query.toExclusive()));
  }
}
