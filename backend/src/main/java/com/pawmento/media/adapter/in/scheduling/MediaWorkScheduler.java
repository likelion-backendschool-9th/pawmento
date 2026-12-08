package com.pawmento.media.adapter.in.scheduling;

import com.pawmento.media.application.port.in.*;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(
    name = "pawmento.media.worker.enabled",
    havingValue = "true",
    matchIfMissing = true)
public class MediaWorkScheduler {
  private final ProcessMediaWorkUseCase worker;
  private final CleanupMediaUseCase cleanup;
  private final ReconcileMediaReferencesUseCase reconciliation;
  private final ExecutorService reconciliationExecutor =
      Executors.newSingleThreadExecutor(
          Thread.ofPlatform().name("media-reference-reconciliation").daemon().factory());
  private final AtomicBoolean reconciling = new AtomicBoolean();

  @Scheduled(fixedDelayString = "${pawmento.media.worker.delay-ms:2000}")
  public void process() {
    try {
      for (int n = 0; n < 10 && worker.processNext(); n++) {}
    } catch (RuntimeException e) {
      log.error("Media worker temporarily unavailable", e);
    }
  }

  @Scheduled(fixedDelayString = "${pawmento.media.worker.cleanup-delay-ms:60000}")
  public void clean() {
    try {
      cleanup.cleanup();
    } catch (RuntimeException e) {
      log.error("Media cleanup temporarily unavailable", e);
    }
  }

  @Scheduled(fixedDelayString = "${pawmento.media.worker.cleanup-delay-ms:60000}")
  public void reconcileReferences() {
    // 자산 잠금을 기다리는 동안에도 공용 스케줄러는 검증과 정리를 실행할 수 있다.
    if (!reconciling.compareAndSet(false, true)) return;
    try {
      reconciliationExecutor.execute(this::reconcileBatch);
    } catch (RejectedExecutionException shutdown) {
      reconciling.set(false);
    }
  }

  private void reconcileBatch() {
    try {
      reconciliation.reconcileNextBatch();
    } catch (RuntimeException failure) {
      log.error("Media reference reconciliation unavailable: {}", failure.getClass().getSimpleName());
    } finally {
      reconciling.set(false);
    }
  }

  @PreDestroy
  void stop() {
    reconciliationExecutor.shutdown();
  }
}
