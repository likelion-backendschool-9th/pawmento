package com.pawmento.media.adapter.out.storage;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.media.application.exception.MediaValidationFailedException;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.*;

class BoundedMediaProcessTest {
  final BoundedMediaProcess process =
      new BoundedMediaProcess(new MediaParserProperties("ffmpeg", "ffprobe", 1, 45, 60));

  @Test
  @DisplayName("#33-S10 파서가 멈추면 제한 시간 안에 프로세스를 종료한다")
  void timeout() {
    long start = System.nanoTime();
    assertThatThrownBy(
            () -> process.run(List.of("/usr/bin/python3", "-c", "import time; time.sleep(10)")))
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaStorageUnavailableException.class)
        .hasCauseInstanceOf(java.util.concurrent.TimeoutException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
  }

  @Test
  @DisplayName("#33-S10 파서의 과도한 출력은 메모리에 쌓지 않고 종료한다")
  void outputLimit() {
    assertThatThrownBy(() -> process.run(List.of("/usr/bin/python3", "-c", "print('x'*70000)")))
        .isInstanceOf(MediaValidationFailedException.class);
  }

  @Test
  @DisplayName("#33-S16 FFmpeg 디스크 쓰기 장애와 알 수 없는 종료는 원인을 보존한 재시도 장애다")
  void outputIoFailure() {
    for (String error :
        new String[] {
          "Error writing trailer: No space left on device",
          "Permission denied",
          "unknown decoder infrastructure fault"
        }) {
      assertThatThrownBy(
              () ->
                  process.run(
                      List.of(
                          "/usr/bin/python3",
                          "-c",
                          "import sys; sys.stderr.write(sys.argv[1]); sys.exit(1)",
                          error)))
          .isInstanceOf(
              com.pawmento.media.application.exception.MediaStorageUnavailableException.class)
          .hasCauseInstanceOf(java.io.IOException.class)
          .satisfies(e -> assertThat(e.getCause().getMessage()).contains(error));
    }
  }

  @Test
  @DisplayName("#33-S3 식별된 형식 불량만 검증 실패로 분류한다")
  void invalidInput() {
    assertThatThrownBy(
            () ->
                process.run(
                    List.of(
                        "/usr/bin/python3",
                        "-c",
                        "import sys;sys.stderr.write('Invalid data found when processing"
                            + " input');sys.exit(1)")))
        .isInstanceOf(MediaValidationFailedException.class)
        .hasCauseInstanceOf(java.io.IOException.class);
  }

  @Test
  @DisplayName("#33-S10 파서 stderr는 배출을 계속하면서 보관 크기를 제한한다")
  void boundedStderr() {
    assertThatThrownBy(
            () ->
                process.run(
                    List.of(
                        "/usr/bin/python3",
                        "-c",
                        "import sys;sys.stderr.write('x'*100000);sys.exit(1)")))
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaStorageUnavailableException.class)
        .satisfies(e -> assertThat(e.getCause().getMessage().length()).isLessThan(17000));
  }

  @Test
  @DisplayName("#268-S3 OS의 CPU 제한은 일반 파서 25초·음성 변환 45초로 구분된다")
  void operatingSystemBudgets() {
    var defaults =
        new BoundedMediaProcess(new MediaParserProperties("ffmpeg", "ffprobe", 30, 45, 60));
    var command =
        List.of(
            "/usr/bin/python3",
            "-c",
            "import resource; print(resource.getrlimit(resource.RLIMIT_CPU)[0])");
    assertThat(defaults.run(command).strip()).isEqualTo("25");
    assertThat(defaults.runAudioConversion(command).strip()).isEqualTo("45");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(ints = {127, 137, 152})
  @DisplayName("#268-S4 강제 종료와 도구 실행 실패는 형식 오류 stderr보다 우선해 원본 보존 장애로 분류한다")
  void abnormalExitBeforeInvalidStderr(int exit) {
    var failure =
        catchThrowable(
            () ->
                process.runAudioConversion(
                    List.of(
                        "/usr/bin/python3",
                        "-c",
                        "import sys;sys.stderr.write('end of file corrupt');sys.exit("
                            + exit
                            + ")")));
    assertThat(failure)
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.class);
    var d =
        ((com.pawmento.media.application.exception.MediaProcessUnavailableException) failure)
            .diagnostic();
    assertThat(d.exitCode()).isEqualTo(exit);
    assertThat(d.cpuMillis()).isNull();
    assertThat(d.stage()).isEqualTo("AUDIO_CONVERSION");
    assertThat(d.cpuLimitSeconds()).isEqualTo(45);
    assertThat(d.timeoutSeconds()).isEqualTo(60);
    assertThat(d.elapsedMillis()).isNotNegative();
    assertThat(d.reason())
        .isEqualTo(
            (exit == 137 || exit == 152)
                ? com.pawmento.media.application.exception.MediaProcessUnavailableException.Reason
                    .ABNORMAL_EXIT
                : com.pawmento.media.application.exception.MediaProcessUnavailableException.Reason
                    .EXECUTION_FAILURE);
  }

  @Test
  @DisplayName("#268-S3/S4 음성은 별도 경과 시간을 사용하고 일반 호출은 기존 시간에 종료한다")
  void separateTimeout() {
    var p = new BoundedMediaProcess(new MediaParserProperties("ffmpeg", "ffprobe", 1, 2, 3));
    var command = List.of("/usr/bin/python3", "-c", "import time;time.sleep(1.2);print('done')");
    assertThat(p.runAudioConversion(command).strip()).isEqualTo("done");
    assertThatThrownBy(() -> p.run(command))
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.class)
        .hasCauseInstanceOf(java.util.concurrent.TimeoutException.class);
  }

  @Test
  @DisplayName("#268-S4 CPU 예산을 넘는 실제 자식 프로세스는 종료하고 재시도 장애로 분류한다")
  void cpuKill() {
    var p = new BoundedMediaProcess(new MediaParserProperties("ffmpeg", "ffprobe", 1, 1, 5));
    var e =
        catchThrowable(
            () -> p.runAudioConversion(List.of("/usr/bin/python3", "-c", "while True: pass")));
    assertThat(e)
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.class);
    var d =
        ((com.pawmento.media.application.exception.MediaProcessUnavailableException) e)
            .diagnostic();
    assertThat(d.reason())
        .isEqualTo(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.Reason
                .ABNORMAL_EXIT);
    assertThat(d.exitCode()).isGreaterThan(128);
  }

  @Test
  @DisplayName("#268-S4 인터럽트는 자식 프로세스를 종료하고 호출 스레드의 인터럽트 상태를 보존한다")
  void interrupt(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
    var pidFile = directory.resolve("pid");
    var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
    var interrupted = new java.util.concurrent.atomic.AtomicBoolean();
    var thread =
        Thread.ofPlatform()
            .daemon()
            .start(
                () -> {
                  try {
                    process.runAudioConversion(
                        List.of(
                            "/usr/bin/python3",
                            "-c",
                            "import"
                                + " os,sys,time;open(sys.argv[1],'w').write(str(os.getpid()));time.sleep(30)",
                            pidFile.toString()));
                  } catch (Throwable e) {
                    failure.set(e);
                    interrupted.set(Thread.currentThread().isInterrupted());
                  }
                });
    try {
      long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
      while (!java.nio.file.Files.exists(pidFile) || java.nio.file.Files.size(pidFile) == 0) {
        if (System.nanoTime() > deadline) throw new AssertionError("자식 프로세스 시작 없음");
        Thread.sleep(10);
      }
      thread.interrupt();
      thread.join(3000);
      assertThat(thread.isAlive()).isFalse();
      assertThat(interrupted.get()).isTrue();
      assertThat(failure.get()).hasCauseInstanceOf(InterruptedException.class);
      long pid = Long.parseLong(java.nio.file.Files.readString(pidFile));
      deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(2);
      while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) {
        if (System.nanoTime() > deadline) throw new AssertionError("인터럽트 후 자식 프로세스 생존");
        Thread.sleep(10);
      }
    } finally {
      thread.interrupt();
      thread.join(3000);
    }
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({"183,false", "183,true", "187,false", "187,true"})
  @DisplayName("#268-S2/S4 FFmpeg AVERROR 종료는 일반·음성 경로 모두 형식 오류로 분류한다")
  void avErrorIsNotASignal(int exit, boolean audio) {
    var command =
        List.of(
            "/usr/bin/python3",
            "-c",
            "import sys;sys.stderr.write('"
                + (exit == 183 ? "Invalid data found when processing input" : "End of file")
                + "');sys.exit("
                + exit
                + ")");
    assertThatThrownBy(
            () -> {
              if (audio) process.runAudioConversion(command);
              else process.run(command);
            })
        .isInstanceOf(MediaValidationFailedException.class)
        .satisfies(
            e ->
                assertThat(((MediaValidationFailedException) e).reason())
                    .isEqualTo("INVALID_MEDIA"));
  }

  @Test
  @DisplayName("#268-S4 없는 파일의 종료 코드 254는 신호 경고가 아닌 기존 실행 장애다")
  void missingFileIsExecutionFailure() {
    var e =
        catchThrowable(
            () ->
                process.run(
                    List.of(
                        "/usr/bin/python3",
                        "-c",
                        "import sys;sys.stderr.write('No such file or directory');sys.exit(254)")));
    assertThat(e)
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.class);
    var failure = (com.pawmento.media.application.exception.MediaProcessUnavailableException) e;
    assertThat(failure.diagnostic().reason())
        .isEqualTo(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.Reason
                .EXECUTION_FAILURE);
    assertThat(failure.budgetRetryCandidate()).isFalse();
  }

  @Test
  @DisplayName("#268-S4 타임아웃은 강제 종료 전에 Linux 프로세스 CPU 시간을 수집한다")
  void timeoutCapturesCpuBeforeKill() {
    var error =
        catchThrowable(() -> process.run(List.of("/usr/bin/python3", "-c", "while True: pass")));
    assertThat(error)
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.class);
    var d =
        ((com.pawmento.media.application.exception.MediaProcessUnavailableException) error)
            .diagnostic();
    assertThat(d.reason())
        .isEqualTo(
            com.pawmento.media.application.exception.MediaProcessUnavailableException.Reason
                .TIMEOUT);
    assertThat(d.cpuMillis()).isNotNull().isNotNegative();
    assertThat(d.exitCode()).isNull();
    assertThat(d.timeoutSeconds()).isEqualTo(1);
    assertThat(d.elapsedMillis()).isGreaterThanOrEqualTo(1000);
  }
}
