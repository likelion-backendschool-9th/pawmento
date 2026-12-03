package com.pawmento.postcard.adapter.out.storage;

import com.pawmento.postcard.application.exception.PostcardStorageUnavailableException;
import java.io.IOException;
import java.io.InputStream;

// 원본 도메인이 연 썸네일을 닫고, 엽서에 복사할 크기만큼만 읽는다.
public final class PostcardThumbnail {
  private static final int MAX_THUMBNAIL = 1024 * 1024;

  private PostcardThumbnail() {}

  public static byte[] read(InputStream content) {
    try (content) {
      byte[] bytes = content.readNBytes(MAX_THUMBNAIL + 1);
      if (bytes.length > MAX_THUMBNAIL) throw new PostcardStorageUnavailableException(null);
      return bytes;
    } catch (IOException e) {
      throw new PostcardStorageUnavailableException(e);
    }
  }
}
