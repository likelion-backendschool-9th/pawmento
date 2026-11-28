package com.pawmento.media.adapter.out.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("pawmento.media.parser")
public record MediaParserProperties(
    @DefaultValue("ffmpeg") String ffmpeg,
    @DefaultValue("ffprobe") String ffprobe,
    @DefaultValue("30") int timeoutSeconds,
    @DefaultValue("45") int audioConversionCpuSeconds,
    @DefaultValue("60") int audioConversionTimeoutSeconds) {
  public MediaParserProperties {
    if (timeoutSeconds < 1 || timeoutSeconds > 60)
      throw new IllegalArgumentException("Parser timeout must be 1..60 seconds");
    if (audioConversionCpuSeconds < 1
        || audioConversionCpuSeconds > 60
        || audioConversionTimeoutSeconds < 1
        || audioConversionTimeoutSeconds > 60
        || audioConversionCpuSeconds > audioConversionTimeoutSeconds)
      throw new IllegalArgumentException(
          "Audio conversion budgets must be 1..60 seconds and CPU <= timeout");
  }
}
