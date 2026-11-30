package com.pawmento.media.application.port.out;

public interface CancelMediaUploadPort {
  void cancel(String temporaryKey);
}
