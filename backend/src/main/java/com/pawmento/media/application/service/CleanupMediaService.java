package com.pawmento.media.application.service;

import com.pawmento.media.application.port.in.CleanupMediaUseCase;
import com.pawmento.media.application.port.out.*;
import java.time.*;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CleanupMediaService implements CleanupMediaUseCase {
  private static final int BATCH_SIZE = 100;

  private final FindMediaCleanupPort find;
  private final MediaCleanupTransactions transactions;
  private final CollectMediaOrphansPort orphans;
  private final Clock clock;

  // 기본 1분 주기로 다음 묶음을 확인하고 끝까지 가면 처음으로 돌아온다.
  // 서버 재시작 후 처음부터 훑어도 모든 자산을 다시 확인하므로 커서는 메모리에만 둔다.
  private final AtomicLong retainedAfterId = new AtomicLong();

  public void cleanup() {
    for (Long id : find.candidates(clock.instant(), BATCH_SIZE)) transactions.schedule(id);

    long afterId = retainedAfterId.get();
    List<Long> retained = find.retainedAfter(afterId, BATCH_SIZE);
    for (Long id : retained) transactions.releaseFileRetention(id);
    retainedAfterId.compareAndSet(afterId, retained.size() < BATCH_SIZE ? 0L : retained.getLast());

    // 마지막 신고 참조의 보존 표시를 먼저 비워야 고아 파일 정리가 24시간 지난 원본과 썸네일을 찾을 수 있다.
    orphans.collect(clock.instant().minus(Duration.ofHours(24)));
  }
}
