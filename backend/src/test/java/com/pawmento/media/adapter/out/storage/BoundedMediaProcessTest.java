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
  @DisplayName("#33-S10 파서 실행 시간·표준 출력·표준 오류의 한도를 지킨다")
  void enforcesParserLimits() {
    long start = System.nanoTime();
    assertThatThrownBy(
            () -> process.run(List.of("/usr/bin/python3", "-c", "import time; time.sleep(10)")))
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaStorageUnavailableException.class)
        .hasCauseInstanceOf(java.util.concurrent.TimeoutException.class);
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));

    assertThatThrownBy(() -> process.run(List.of("/usr/bin/python3", "-c", "print('x'*70000)")))
        .isInstanceOf(MediaValidationFailedException.class);

    assertThatThrownBy(
            () ->
                process.run(
                    List.of(
                        "/usr/bin/python3",
                        "-c",
                        "import sys;sys.stderr.write('x'*100000);sys.exit(1)")))
        .isInstanceOf(
            com.pawmento.media.application.exception.MediaStorageUnavailableException.class)
        .hasCauseInstanceOf(java.io.IOException.class)
        .satisfies(
            e ->
                assertThat(e.getCause().getMessage())
                    .startsWith("Media process exited 1: ")
                    .contains("x".repeat(100))
                    .hasSizeLessThan(17000));
  }

  @Test
  @DisplayName("#33-S16 [장애] FFmpeg 디스크 쓰기 장애와 알 수 없는 종료는 원인을 보존한 재시도 장애다")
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
  @DisplayName("#268-S3 일반·음성 예산을 따로 설정하고 실제 CPU 제한은 기본 25·45초다")
  void operatingSystemBudgets() {
    var command =
        List.of(
            "/usr/bin/python3",
            "-c",
            "import resource; print(resource.getrlimit(resource.RLIMIT_CPU)[0])");
    var context = MediaParserPropertiesTest.parserContext();
    context.run(
        c -> {
          assertThat(c).hasNotFailed();
          var defaults = c.getBean(MediaParserProperties.class);
          assertThat(defaults.timeoutSeconds()).isEqualTo(30);
          assertThat(defaults.audioConversionCpuSeconds()).isEqualTo(45);
          assertThat(defaults.audioConversionTimeoutSeconds()).isEqualTo(60);
          var configured = new BoundedMediaProcess(defaults);
          assertThat(configured.run(command).strip()).isEqualTo("25");
          assertThat(configured.runAudioConversion(command).strip()).isEqualTo("45");
        });

    context
        .withPropertyValues(
            "pawmento.media.parser.timeout-seconds=3",
            "pawmento.media.parser.audio-conversion-cpu-seconds=10",
            "pawmento.media.parser.audio-conversion-timeout-seconds=20")
        .run(
            c -> {
              assertThat(c).hasNotFailed();
              var p = c.getBean(MediaParserProperties.class);
              assertThat(p.timeoutSeconds()).isEqualTo(3);
              assertThat(p.audioConversionCpuSeconds()).isEqualTo(10);
              assertThat(p.audioConversionTimeoutSeconds()).isEqualTo(20);
            });
  }

  @Test
  @DisplayName("#268-S3/S4 [장애] 음성은 별도 경과 시간을 사용하고 일반 호출은 기존 시간에 종료한다")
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
  @DisplayName("#268-S4 [장애] CPU 예산을 넘는 실제 자식 프로세스는 종료하고 재시도 장애로 분류한다")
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
  @DisplayName("#268-S4 [장애] 인터럽트는 자식 프로세스를 종료하고 호출 스레드의 인터럽트 상태를 보존한다")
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

  @Test
  @DisplayName("#268-S4 [장애] 타임아웃은 강제 종료 전에 Linux 프로세스 CPU 시간을 수집한다")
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
