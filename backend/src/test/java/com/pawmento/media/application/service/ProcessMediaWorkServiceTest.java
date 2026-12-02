package com.pawmento.media.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.application.port.out.*;
import com.pawmento.media.domain.*;
import com.pawmento.media.domain.exception.InvalidMediaStateException;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

@org.junit.jupiter.api.extension.ExtendWith(
    org.springframework.boot.test.system.OutputCaptureExtension.class)
class ProcessMediaWorkServiceTest {
  final MediaWorkTransactions tx = mock(MediaWorkTransactions.class);
  final LoadMediaAssetPort load = mock(LoadMediaAssetPort.class);
  final ValidateMediaFilePort validator = mock(ValidateMediaFilePort.class);
  final DeleteMediaFilesPort deletion = mock(DeleteMediaFilesPort.class);
  final DeleteMediaUploadPort temporary = mock(DeleteMediaUploadPort.class);
  final InspectMediaReferencesPort references = mock(InspectMediaReferencesPort.class);
  final ProcessMediaWorkService service =
      new ProcessMediaWorkService(
          tx,
          load,
          validator,
          deletion,
          temporary,
          references,
          mock(ClassifyMediaPersistenceFailurePort.class));
  final MediaWork work = new MediaWork(1L, UUID.randomUUID().toString(), 1, "VALIDATE");

  MediaAsset asset() {
    var a =
        MediaAsset.create(
            1L,
            2L,
            "DIARY_ATTACHMENT",
            "a.png",
            "image/png",
            3,
            UUID.randomUUID().toString(),
            Instant.now());
    a.begin(Instant.now());
    a.received(new StoredUpload(3, "hash"), Instant.now());
    return a;
  }

  @Test
  @DisplayName("#32-S11 물리 삭제 직전에 실제 첨부가 확인되면 파일을 보존한다")
  void protectsActualReferences() {
    var a = asset();
    a.requestDeletion(Instant.now());
    var w = new MediaWork(1L, work.token(), 1, "DELETE");
    when(tx.claim()).thenReturn(Optional.of(w));
    when(load.findById(1L)).thenReturn(Optional.of(a));
    when(references.isReferenced(any())).thenReturn(true);
    service.processNext();
    verifyNoInteractions(deletion, temporary);
    verify(tx).retry(w, "IllegalStateException", false);
  }

  @BeforeEach
  void setup() {
    when(tx.claim()).thenReturn(Optional.of(work));
    when(load.findById(1L)).thenReturn(Optional.of(asset()));
  }

  @Test
  @DisplayName("#33-S5 [장애] 최종 파일 생성 뒤 DB 실패 시 파일을 삭제하지 않고 재시도한다")
  void uncertainCommit() {
    var result = new VerifiedMedia(work.token(), "image/png", 3, "a".repeat(64), null, 1, 1, 2L);
    when(validator.validate(any(), eq(work.token())))
        .thenReturn(new MediaValidationResult(result, Optional.empty()));
    doThrow(
            new com.pawmento.media.application.exception.MediaPersistenceUnavailableException(
                new java.io.IOException("database")))
        .when(tx)
        .success(work, result, Optional.empty());
    assertThat(service.processNext()).isTrue();
    verify(tx).retry(work, "MediaPersistenceUnavailableException", true);
    verifyNoInteractions(deletion, temporary);
  }

  @Test
  @DisplayName("#33-S16 [장애] READY 이후 임시 파일 정리 실패는 READY를 유지하고 재시도한다")
  void cleanupFailure() {
    var a = asset();
    a.validated(
        new VerifiedMedia(work.token(), "image/png", 3, "a".repeat(64), null, 1, 1, null),
        Instant.now());
    when(load.findById(1L)).thenReturn(Optional.of(a));
    doThrow(new MediaStorageUnavailableException())
        .when(temporary)
        .delete(a.getTemporaryStorageKey());
    service.processNext();
    verifyNoInteractions(validator);
    verify(tx).retry(work, "MediaStorageUnavailableException", true);
    verify(tx, never()).finished(work);
    assertThat(a.getStatus()).isEqualTo(MediaUploadStatus.READY);
  }

  @Test
  @DisplayName("#33-S7 [동시성] 이전 임대 완료가 거부되면 새 작업이 사용할 원본을 삭제하지 않는다")
  void staleWorkerKeepsInput() {
    var result = new VerifiedMedia(work.token(), "image/png", 3, "a".repeat(64), null, 1, 1, null);
    when(validator.validate(any(), eq(work.token())))
        .thenReturn(new MediaValidationResult(result, Optional.empty()));
    when(tx.success(work, result, Optional.empty())).thenReturn(false);
    service.processNext();
    verifyNoInteractions(temporary, deletion);
    verify(tx, never()).finished(work);
  }

  @Test
  @DisplayName("#33-S16 [장애] 저장소 장애는 여섯 번까지 재시도하고 내부 계약 오류는 원본을 보존한 채 중단한다")
  void retryAndPermanentFailure() {
    var policy = MediaPolicy.defaults();
    var start = Instant.parse("2026-11-17T00:00:00Z");
    var now = start;
    var job = MediaJob.pending(1L, start);
    when(validator.validate(any(), anyString()))
        .thenThrow(new MediaStorageUnavailableException(new java.io.IOException("disk full")));
    for (int n = 0; n < 6; n++) {
      var attempt = job.claim(now, UUID.randomUUID().toString(), policy);
      when(tx.claim()).thenReturn(Optional.of(attempt));
      recordJobFailure(attempt, job, now, policy);
      service.processNext();
      verify(tx).retry(attempt, "MediaStorageUnavailableException", true);
      assertThat(job.getStatus()).as("시도 %s", n + 1).isEqualTo(MediaJob.Status.RETRY);
      now = job.getNextAttemptAt();
    }
    assertThat(job.getAttempts()).isEqualTo(6);
    verify(tx, never()).rejected(any(), anyString());

    var attempt = job.claim(now, UUID.randomUUID().toString(), policy);
    when(tx.claim()).thenReturn(Optional.of(attempt));
    recordJobFailure(attempt, job, now, policy);
    doThrow(new IllegalArgumentException("invalid key"))
        .when(validator)
        .validate(any(), anyString());
    service.processNext();
    verify(tx).retry(attempt, "IllegalArgumentException", false);
    verifyNoInteractions(temporary, deletion);
    assertThat(job.getStatus()).isEqualTo(MediaJob.Status.FAILED);
    assertThatThrownBy(
            () -> job.claim(start.plusSeconds(100000), UUID.randomUUID().toString(), policy))
        .isInstanceOf(InvalidMediaStateException.class);
  }

  private void recordJobFailure(MediaWork attempt, MediaJob job, Instant now, MediaPolicy policy) {
    doAnswer(
            invocation -> {
              job.fail(now, invocation.getArgument(1), invocation.getArgument(2), policy);
              return null;
            })
        .when(tx)
        .retry(eq(attempt), anyString(), anyBoolean());
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "1,TIMEOUT,false",
    "2,ABNORMAL_EXIT,false",
    "3,TIMEOUT,true",
    "4,ABNORMAL_EXIT,true",
    "3,EXECUTION_FAILURE,false",
    "3,INTERRUPTED,false"
  })
  @DisplayName("#268-S7 반복 예산 실패는 세 번째 시도부터 경고하고 원본 보존·재시도를 유지한다")
  void budgetWarning(
      int attempt,
      String reason,
      boolean expected,
      org.springframework.boot.test.system.CapturedOutput output) {
    var current = new MediaWork(1L, work.token(), attempt, "VALIDATE");
    when(tx.claim()).thenReturn(Optional.of(current));
    var r = MediaProcessUnavailableException.Reason.valueOf(reason);
    var diagnostic =
        new MediaProcessUnavailableException.Diagnostic(
            "AUDIO_CONVERSION",
            r,
            r == MediaProcessUnavailableException.Reason.ABNORMAL_EXIT ? 137 : null,
            45,
            60,
            60000,
            null);
    when(validator.validate(any(), anyString()))
        .thenThrow(
            new MediaProcessUnavailableException(
                new java.io.IOException("process failure"), diagnostic));
    service.processNext();
    var warning =
        output.getAll().lines().filter(l -> l.contains("MEDIA_VALIDATION_BUDGET_RETRY")).toList();
    assertThat(warning).hasSize(expected ? 1 : 0);
    if (expected)
      assertThat(warning.getFirst())
          .contains(
              "assetId=1",
              "attempt=" + attempt,
              "stage=AUDIO_CONVERSION",
              "reason=" + reason,
              "cpuLimitSeconds=45",
              "timeoutSeconds=60",
              "elapsedMillis=60000")
          .doesNotContain(work.token(), "process failure");
    verify(tx).retry(current, "MediaProcessUnavailableException", true);
    verify(tx, never()).rejected(any(), anyString());
    verifyNoInteractions(temporary, deletion);
  }

  @Test
  @DisplayName("#268-S7 형식 오류는 세 번째 시도라도 반복 예산 경고로 분류하지 않는다")
  void noBudgetWarningForFormatError(org.springframework.boot.test.system.CapturedOutput output) {
    var current = new MediaWork(1L, work.token(), 3, "VALIDATE");
    when(tx.claim()).thenReturn(Optional.of(current));
    when(validator.validate(any(), anyString()))
        .thenThrow(new MediaValidationFailedException("INVALID_MEDIA"));
    when(tx.rejected(current, "INVALID_MEDIA")).thenReturn(true);
    service.processNext();
    assertThat(output.getAll()).doesNotContain("MEDIA_VALIDATION_BUDGET_RETRY");
    verify(tx).rejected(current, "INVALID_MEDIA");
    verify(tx, never()).retry(any(), anyString(), anyBoolean());
  }

  @Test
  @DisplayName("#268-S7 세 번째 검증 성공에는 예산 경고를 남기지 않는다")
  void noWarningOnSuccess(org.springframework.boot.test.system.CapturedOutput output) {
    var current = new MediaWork(1L, work.token(), 3, "VALIDATE");
    when(tx.claim()).thenReturn(Optional.of(current));
    var verified =
        new VerifiedMedia(work.token(), "image/png", 3, "a".repeat(64), null, 1, 1, null);
    when(validator.validate(any(), anyString()))
        .thenReturn(new MediaValidationResult(verified, Optional.empty()));
    when(tx.success(current, verified, Optional.empty())).thenReturn(true);
    service.processNext();
    assertThat(output.getAll()).doesNotContain("MEDIA_VALIDATION_BUDGET_RETRY");
    verify(tx).finished(current);
    verify(tx, never()).retry(any(), anyString(), anyBoolean());
  }
}
