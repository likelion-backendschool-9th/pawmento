package com.pawmento.media.application.port.out;

import com.pawmento.media.domain.*;

public interface ValidateMediaFilePort {
  MediaValidationResult validate(MediaAsset asset, String outputKey);
}
