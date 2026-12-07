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
    require(auxiliary.end() == bytes.length);
    if (auxiliary.mpfStart() >= 0) {
      var tiff = mpfTiff(bytes, auxiliary);
      verifyAttributes(tiff, uint(tiff, 4), 8, 0, true);
    }

    Path first = work.resolve("primary.jpg");
    Path second = work.resolve("auxiliary.jpg");
    writeImage(first, bytes, 0, primary);
    writeImage(second, bytes, primary.end(), auxiliary);
    return new Inputs(first, second);
  }

  private static void writeImage(Path file, byte[] bytes, int start, Envelope image)
      throws IOException {
    try (var out = Files.newOutputStream(file, StandardOpenOption.CREATE_NEW)) {
      if (image.mpfStart() < 0) {
        out.write(bytes, start, image.end() - start);
        return;
      }
      out.write(bytes, start, image.mpfStart() - start);
      out.write(bytes, image.mpfEnd(), image.end() - image.mpfEnd());
    }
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

  private static ByteBuffer mpfTiff(byte[] bytes, Envelope image) {
    int base = image.mpfStart() + 8;
    int end = image.mpfEnd();
    require(end - base >= 8);
    int order = word(bytes, base);
    require(order == 0x4949 || order == 0x4d4d);
    var tiff = ByteBuffer.wrap(bytes, base, end - base).slice()
        .order(order == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
    require(tiff.getShort(2) == 42);
    return tiff;
  }

  private static void verifyIndex(byte[] bytes, Envelope primary) {
    int base = primary.mpfStart() + 8;
    var tiff = mpfTiff(bytes, primary);
    long offset = uint(tiff, 4);
    int tableEnd = ifdEnd(tiff, offset, 8);
    int ifd = (int) offset;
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
    long attributes = uint(tiff, tableEnd - 4);
    if (attributes != 0) verifyAttributes(tiff, attributes, tableEnd, entries, false);

    int first = (int) entries;
    require(uint(tiff, first + 8) == 0 && uint(tiff, first + 4) == primary.end());
    int second = first + 16;
    require(base + uint(tiff, second + 8) == primary.end()
        && uint(tiff, second + 4) == bytes.length - primary.end());
  }

  private static int ifdEnd(ByteBuffer tiff, long offset, int minimum) {
    require(offset >= minimum && offset <= tiff.limit() - 6);
    int start = (int) offset;
    int end = start + 2 + Short.toUnsignedInt(tiff.getShort(start)) * 12 + 4;
    require(end <= tiff.limit());
    return end;
  }

  private static void verifyAttributes(
      ByteBuffer tiff, long offset, int minimum, long indexEntries, boolean requireVersion) {
    int end = ifdEnd(tiff, offset, minimum);
    require(indexEntries == 0 || end <= indexEntries || offset >= indexEntries + 32);
    require(uint(tiff, end - 4) == 0);
    boolean version = false;
    for (int at = (int) offset + 2; at < end - 4; at += 12) {
      int tag = Short.toUnsignedInt(tiff.getShort(at));
      require(tag < 0xb001 || tag > 0xb004);
      if (tag == 0xb000) {
        require(!version && tiff.getShort(at + 2) == 7 && uint(tiff, at + 4) == 4
            && tiff.get(at + 8) == '0' && tiff.get(at + 9) == '1'
            && tiff.get(at + 10) == '0' && tiff.get(at + 11) == '0');
        version = true;
      }
    }
    require(!requireVersion || version);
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
