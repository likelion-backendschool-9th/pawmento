package com.pawmento.media.application.port.out;

import com.pawmento.media.domain.*;
import java.io.InputStream;
import java.util.Optional;

/** 해시·크기를 검증한 원본 사본에서만 호출한다. 미동의는 GPS 태그만 검사한다. */
public interface ExtractMediaLocationPort {
  Optional<MediaLocationCandidate> extract(
      InputStream original, String mime, MediaLocationConsent consent);
}
