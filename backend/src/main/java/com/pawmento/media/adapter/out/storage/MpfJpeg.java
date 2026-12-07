package com.pawmento.media.adapter.out.storage;

import com.pawmento.media.application.exception.MediaValidationFailedException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

final class MpfJpeg {
  record Inputs(Path primary, Path auxiliary) {}

  private record Envelope(int end, int mpfStart, int mpfEnd) {}

  private MpfJpeg() {}

  static Inputs split(Path original, Path work) throws IOException {
    byte[] bytes = Files.readAllBytes(original);
    var primary = scan(bytes, 0, bytes.length, true);
    if (primary.mpfStart() < 0) {
      StaticImageEnvelope.check(original, "image/jpeg");
      return new Inputs(original, null);
    }
    verifyIndex(bytes, primary);
    var auxiliary = scan(bytes, primary.end(), bytes.length, false);
    require(auxiliary.end() == bytes.length && auxiliary.mpfStart() < 0);

    Path first = work.resolve("primary.jpg");
    Path second = work.resolve("auxiliary.jpg");
    try (var out = Files.newOutputStream(first, StandardOpenOption.CREATE_NEW)) {
      out.write(bytes, 0, primary.mpfStart());
      out.write(bytes, primary.mpfEnd(), primary.end() - primary.mpfEnd());
    }
    try (var out = Files.newOutputStream(second, StandardOpenOption.CREATE_NEW)) {
      out.write(bytes, primary.end(), bytes.length - primary.end());
    }
    return new Inputs(first, second);
  }

  static void checkSingleImage(Path original) throws IOException {
    byte[] bytes = Files.readAllBytes(original);
    var image = scan(bytes, 0, bytes.length, false);
    require(image.end() == bytes.length && image.mpfStart() < 0);
  }

  private static Envelope scan(byte[] bytes, int start, int limit, boolean detectMpf) {
    require(limit - start >= 4 && word(bytes, start) == 0xffd8);
    int pos = start + 2;
    int mpfStart = -1;
    int mpfEnd = -1;
    boolean entropy = false;
    boolean sawScan = false;
    while (pos < limit) {
      if (entropy && unsigned(bytes[pos]) != 0xff) {
        pos++;
        continue;
      }
      require(unsigned(bytes[pos++]) == 0xff);
      while (pos < limit && unsigned(bytes[pos]) == 0xff) pos++;
      require(pos < limit);
      int markerStart = pos - 1;
      int marker = unsigned(bytes[pos++]);
      if (entropy && (marker == 0 || (marker >= 0xd0 && marker <= 0xd7))) continue;
      if (marker == 0xd9) {
        require(sawScan);
        return new Envelope(pos, mpfStart, mpfEnd);
      }
      require(marker >= 0xc0 && (marker < 0xd0 || marker > 0xd9) && limit - pos >= 2);
      int length = word(bytes, pos);
      require(length >= 2 && length <= limit - pos);
      int end = pos + length;
      if (marker == 0xe2 && length >= 6 && word(bytes, pos + 2) == 0x4d50
          && word(bytes, pos + 4) == 0x4600) {
        require(mpfStart < 0 && !sawScan);
        mpfStart = markerStart;
        mpfEnd = end;
      }
      // With no MPF in the header, let the existing decoder classify scan damage first.
      if (detectMpf && marker == 0xda && mpfStart < 0) return new Envelope(end, -1, -1);
      entropy = marker == 0xda;
      sawScan |= entropy;
      pos = end;
    }
    throw new MediaValidationFailedException("INVALID_STATIC_IMAGE");
  }

  private static void verifyIndex(byte[] bytes, Envelope primary) {
    int base = primary.mpfStart() + 8;
    int end = primary.mpfEnd();
    require(end - base >= 8);
    int order = word(bytes, base);
    require(order == 0x4949 || order == 0x4d4d);
    var tiff = ByteBuffer.wrap(bytes, base, end - base).slice()
        .order(order == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
    require(tiff.getShort(2) == 42);
    long offset = uint(tiff, 4);
    require(offset >= 8 && offset <= tiff.limit() - 2);
    int ifd = (int) offset;
    int count = Short.toUnsignedInt(tiff.getShort(ifd));
    int tableEnd = ifd + 2 + count * 12 + 4;
    require(tableEnd <= tiff.limit() && uint(tiff, tableEnd - 4) == 0);
    boolean version = false;
    boolean countFound = false;
    long entries = -1;
    for (int at = ifd + 2; at < tableEnd - 4; at += 12) {
      int tag = Short.toUnsignedInt(tiff.getShort(at));
      int type = Short.toUnsignedInt(tiff.getShort(at + 2));
      long size = uint(tiff, at + 4);
      switch (tag) {
        case 0xb000 -> {
          require(!version && type == 7 && size == 4
              && word(bytes, base + at + 8) == 0x3031 && word(bytes, base + at + 10) == 0x3030);
          version = true;
        }
        case 0xb001 -> {
          require(!countFound && type == 4 && size == 1 && uint(tiff, at + 8) == 2);
          countFound = true;
        }
        case 0xb002 -> {
          require(entries < 0 && type == 7 && size == 32);
          entries = uint(tiff, at + 8);
        }
        default -> { }
      }
    }
    require(version && countFound && entries >= tableEnd && entries <= tiff.limit() - 32);
    int first = (int) entries;
    require(uint(tiff, first + 8) == 0 && uint(tiff, first + 4) == primary.end());
    int second = first + 16;
    require(base + uint(tiff, second + 8) == primary.end()
        && uint(tiff, second + 4) == bytes.length - primary.end());
  }

  private static long uint(ByteBuffer bytes, int offset) {
    return Integer.toUnsignedLong(bytes.getInt(offset));
  }

  private static int word(byte[] bytes, int offset) {
    return (unsigned(bytes[offset]) << 8) | unsigned(bytes[offset + 1]);
  }

  private static int unsigned(byte value) {
    return Byte.toUnsignedInt(value);
  }

  private static void require(boolean condition) {
    if (!condition) throw new MediaValidationFailedException("INVALID_STATIC_IMAGE");
  }
}
