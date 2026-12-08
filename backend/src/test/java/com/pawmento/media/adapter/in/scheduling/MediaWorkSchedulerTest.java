package com.pawmento.media.adapter.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MediaWorkSchedulerTest {

  @Test
  @DisplayName("#969-S5 보정이 대기 중이어도 공용 스케줄러에서 업로드 검증과 정리를 실행한다")
  void waitingReconciliationDoesNotDelayExistingWork() throws Exception {
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var batches = new AtomicInteger();
    var verified = new AtomicInteger();
    var cleaned = new AtomicInteger();
    var scheduler = new MediaWorkScheduler(() -> {
      verified.incrementAndGet();
      return false;
    }, cleaned::incrementAndGet, () -> {
      batches.incrementAndGet();
      entered.countDown();
      try {
        release.await();
      } catch (InterruptedException failure) {
        Thread.currentThread().interrupt();
      }
    });
    try (var sharedScheduler = Executors.newSingleThreadExecutor()) {
      try {
        sharedScheduler.submit(scheduler::reconcileReferences);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
        sharedScheduler.submit(() -> {
          scheduler.reconcileReferences();
          scheduler.process();
          scheduler.clean();
        }).get(5, TimeUnit.SECONDS);
        assertThat(batches.get()).isEqualTo(1);
        assertThat(verified.get()).isEqualTo(1);
        assertThat(cleaned.get()).isEqualTo(1);
      } finally {
        release.countDown();
        scheduler.stop();
      }
    }
  }
}
