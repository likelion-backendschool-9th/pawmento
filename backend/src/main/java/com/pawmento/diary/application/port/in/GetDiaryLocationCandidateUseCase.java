package com.pawmento.diary.application.port.in;

public interface GetDiaryLocationCandidateUseCase {
  DiaryLocationCandidateResult get(GetDiaryLocationCandidateQuery query);
}
