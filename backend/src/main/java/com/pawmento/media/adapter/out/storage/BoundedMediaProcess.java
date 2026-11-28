package com.pawmento.media.adapter.out.storage;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.application.exception.MediaValidationFailedException;
import com.pawmento.media.application.port.out.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Component
@Slf4j
@RequiredArgsConstructor
public class BoundedMediaProcess {
  private final MediaParserProperties properties;

  public String run(List<String> args) {
    return run(args, 25, properties.timeoutSeconds(), "PARSER");
  }

  public String runAudioConversion(List<String> args) {
    return run(
        args,
        properties.audioConversionCpuSeconds(),
        properties.audioConversionTimeoutSeconds(),
        "AUDIO_CONVERSION");
  }

  private String run(List<String> args, int cpuLimit, int timeout, String stage) {
    long started = System.nanoTime();
    // util-linux prlimit caps the child and all of its decoder threads. No shell or user options.
    var command =
        new ArrayList<>(
            List.of(
                "prlimit",
                "--as=1073741824",
                "--cpu=" + cpuLimit,
                "--fsize=16777216",
                "--nofile=64",
                "--"));
    command.addAll(args);
    Process process;
    try {
      process = new ProcessBuilder(command).start();
    } catch (IOException e) {
      throw new MediaStorageUnavailableException(e);
    }
    var pool = Executors.newVirtualThreadPerTaskExecutor();
    try {
      var errors = pool.submit(() -> diagnostic(process.getErrorStream()));
      var output =
          pool.submit(
              () -> {
                try (var in = process.getInputStream();
                    var bytes = new ByteArrayOutputStream()) {
                  byte[] buffer = new byte[4096];
                  int n, total = 0;
                  while ((n = in.read(buffer)) != -1) {
                    total += n;
                    if (total > 65536) {
                      process.destroyForcibly();
                      throw new OutputLimitException();
                    }
                    bytes.write(buffer, 0, n);
                  }
                  return bytes.toString(StandardCharsets.UTF_8);
                }
              });
      if (!process.waitFor(timeout, TimeUnit.SECONDS)) {
        Long cpuMillis = readCpuMillis(process);
        process.destroyForcibly();
        throw failure(
            new TimeoutException("Media process timed out"),
            MediaProcessUnavailableException.Reason.TIMEOUT,
            null,
            cpuMillis,
            stage,
            cpuLimit,
            timeout,
            started);
      }
      String result = output.get(2, TimeUnit.SECONDS);
      String stderr = errors.get(2, TimeUnit.SECONDS);
      if (process.exitValue() != 0) {
        int exit = process.exitValue();
        var cause = new IOException("Media process exited " + exit + ": " + stderr);
        // 필요한 신호 코드만 우선한다. FFmpeg의 AVERROR 종료 코드(183/187 등)와 구분한다.
        if (exit == 137 || exit == 152)
          throw failure(
              cause,
              MediaProcessUnavailableException.Reason.ABNORMAL_EXIT,
              exit,
              null,
              stage,
              cpuLimit,
              timeout,
              started);
        // Positive identification only: unknown errors are infrastructure failures, never a reason
        // to delete input.
        String error = stderr.toLowerCase(Locale.ROOT);
        boolean ioFailure =
            List.of(
                    "no space left",
                    "input/output error",
                    "permission denied",
                    "read-only file system",
                    "cannot allocate memory",
                    "too many open files",
                    "resource temporarily unavailable",
                    "file too large",
                    "disk quota",
                    "error opening output",
                    "error writing",
                    "error closing")
                .stream()
                .anyMatch(error::contains);
        boolean invalid =
            List.of(
                    "invalid data found",
                    "error while decoding",
                    "invalid png",
                    "invalid jpeg",
                    "no jpeg data",
                    "invalid chunk",
                    "crc mismatch",
                    "corrupt",
                    "invalid frame",
                    "invalid nal",
                    "end of file")
                .stream()
                .anyMatch(error::contains);
        if (process.exitValue() != 127 && invalid && !ioFailure)
          throw new MediaValidationFailedException("INVALID_MEDIA", cause);
        throw failure(
            cause,
            MediaProcessUnavailableException.Reason.EXECUTION_FAILURE,
            exit,
            null,
            stage,
            cpuLimit,
            timeout,
            started);
      }
      return result;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw failure(
          e,
          MediaProcessUnavailableException.Reason.INTERRUPTED,
          null,
          readCpuMillis(process),
          stage,
          cpuLimit,
          timeout,
          started);
    } catch (ExecutionException e) {
      if (e.getCause() instanceof OutputLimitException)
        throw new MediaValidationFailedException("PARSER_OUTPUT_LIMIT", e.getCause());
      throw new MediaStorageUnavailableException(e.getCause());
    } catch (TimeoutException e) {
      throw new MediaStorageUnavailableException(e);
    } finally {
      if (process.isAlive()) process.destroyForcibly();
      pool.shutdownNow();
    }
  }

  private static Long readCpuMillis(Process process) {
    try {
      return process.info().totalCpuDuration().map(java.time.Duration::toMillis).orElse(null);
    } catch (RuntimeException ignored) {
      // 수집 실패가 원래 장애를 덮어쓰지 않는다. 종료 전에도 정보 제공은 보장되지 않는다.
      return null;
    }
  }

  private static MediaProcessUnavailableException failure(
      Throwable cause,
      MediaProcessUnavailableException.Reason reason,
      Integer exitCode,
      Long cpuMillis,
      String stage,
      int cpuLimit,
      int timeout,
      long started) {
    var diagnostic =
        new MediaProcessUnavailableException.Diagnostic(
            stage,
            reason,
            exitCode,
            cpuLimit,
            timeout,
            TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started),
            cpuMillis);
    log.warn(
        "MEDIA_PROCESS_FAILED stage={} reason={} exitCode={} cpuLimitSeconds={} timeoutSeconds={}"
            + " elapsedMillis={} cpuMillis={}",
        stage,
        reason,
        exitCode,
        cpuLimit,
        timeout,
        diagnostic.elapsedMillis(),
        cpuMillis);
    return new MediaProcessUnavailableException(cause, diagnostic);
  }

  private static final class OutputLimitException extends IOException {}

  private static String diagnostic(InputStream input) throws IOException {
    try (input;
        var bytes = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[4096];
      int n;
      while ((n = input.read(buffer)) != -1) {
        int keep = Math.min(n, 16384 - bytes.size());
        if (keep > 0) bytes.write(buffer, 0, keep);
      }
      return bytes.toString(StandardCharsets.UTF_8);
    }
  }
}
