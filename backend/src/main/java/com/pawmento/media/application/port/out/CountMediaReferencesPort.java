package com.pawmento.media.application.port.out;

import com.pawmento.media.domain.MediaPurpose;

public interface CountMediaReferencesPort {
  long count(Long assetId, MediaPurpose purpose);
}
