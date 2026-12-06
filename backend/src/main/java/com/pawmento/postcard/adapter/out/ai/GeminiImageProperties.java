package com.pawmento.postcard.adapter.out.ai;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("pawmento.postcard.gemini")
public record GeminiImageProperties(
    @DefaultValue("") String apiKey,
    @DefaultValue("gemini-nano-banana-2.1") String model) {}
