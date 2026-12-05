package com.pawmento.diary.application.port.in;

public interface GetDiarySummaryUseCase {
  GetDiarySummaryResult get(GetDiarySummaryQuery query);
}
