package com.pawmento.diary.application.port.in;

import java.util.List;

public record ListSharedDiaryLocationIdsQuery(Long memberId, Long petId, List<Long> diaryIds) {}
