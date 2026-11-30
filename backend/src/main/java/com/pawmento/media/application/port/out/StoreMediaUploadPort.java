package com.pawmento.media.application.port.out;

import com.pawmento.media.domain.StoredUpload;
import java.io.InputStream;
import java.util.function.Consumer;

public interface StoreMediaUploadPort {
  StoredUpload store(String key, InputStream input, long maxBytes);

  /** 수신기 등록 후, 저장 파일 생성만 짧은 승인 경계 안에서 실행한다. */
  StoredUpload store(
      String key, InputStream input, long maxBytes, Consumer<Runnable> authorizeCreation);
}
