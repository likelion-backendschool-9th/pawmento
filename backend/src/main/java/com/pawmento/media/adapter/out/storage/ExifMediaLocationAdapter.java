package com.pawmento.media.adapter.out.storage;

import com.pawmento.media.application.exception.*;
import com.pawmento.media.application.port.out.ExtractMediaLocationPort;
import com.pawmento.media.domain.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import org.springframework.stereotype.Component;

/**
 * 이미지/썸네일 디코더가 아닌 GPS 전용 리더. 파일 15MiB, EXIF 합계 1MiB, EXIF 블록 16개, IFD 8개, 디렉터리당 엔트리 256개로 탐색을 제한한다.
 * 표준 EXIF/Interop IFD만 고정 횟수로 방문하며 MakerNote를 해석하거나 오프셋만큼 메모리를 할당하지 않는다.
 *
 * @see <a href="https://www.w3.org/TR/png-3/#eXIf">PNG eXIf</a>
 * @see <a href="https://developers.google.com/speed/webp/docs/riff_container">WebP EXIF</a>
 */
@Component
public class ExifMediaLocationAdapter implements ExtractMediaLocationPort {
  private static final int MAX_EXIF_BYTES = 1024 * 1024;

  @Override
  public Optional<MediaLocationCandidate> extract(
      InputStream original, String mime, MediaLocationConsent consent) {
    if (!Set.of("image/jpeg", "image/png", "image/webp").contains(mime))
      throw new IllegalArgumentException("Unsupported location image type");
    try {
      byte[] file = original.readNBytes((int) MediaAsset.MAX_FILE_BYTES + 1);
      if (file.length > MediaAsset.MAX_FILE_BYTES)
        throw new MediaValidationFailedException("FILE_TOO_LARGE");
      var blocks = blocks(file, mime);
      boolean found = false;
      MediaLocationCandidate candidate = null;
      for (var tiff : blocks) {
        try {
          var gps = gpsDirectory(tiff, consent.granted());
          if (gps == null) continue;
          // 여러 GPS 디렉터리는 모호하므로 대표 좌표로 사용하지 않는다.
          if (found) return Optional.empty();
          found = true;
          candidate = coordinates(gps, consent.revision());
        } catch (MalformedExif e) {
          if (!consent.granted())
            throw new MediaValidationFailedException("INVALID_LOCATION_METADATA");
          return Optional.empty();
        }
      }
      return Optional.ofNullable(candidate);
    } catch (IOException e) {
      throw new MediaStorageUnavailableException(e);
    } catch (MalformedExif e) {
      throw new MediaValidationFailedException("INVALID_LOCATION_METADATA");
    }
  }

  private List<ByteBuffer> blocks(byte[] file, String mime) {
    var result = new ArrayList<ByteBuffer>();
    var b = ByteBuffer.wrap(file);
    if (mime.equals("image/jpeg")) {
      int i = 2;
      boolean scan = false;
      while (i < file.length) {
        if ((file[i++] & 255) != 255) {
          if (!scan) throw new MalformedExif();
          continue;
        }
        while (i < file.length && (file[i] & 255) == 255) i++;
        if (i >= file.length) throw new MalformedExif();
        int marker = file[i++] & 255;
        if (marker == 1 || marker == 0 && scan || marker >= 0xd0 && marker <= 0xd7) continue;
        if (marker == 0xd9) {
          if (i != file.length) throw new MalformedExif();
          break;
        }
        int length = ushort(b, i);
        if (length < 2 || length > file.length - i) throw new MalformedExif();
        if (marker == 0xe1 && ascii(file, i + 2, "Exif\0\0")) add(result, b, i + 8, length - 8);
        if (marker == 0xda) scan = true;
        i += length;
      }
    } else {
      boolean png = mime.equals("image/png");
      b.order(png ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
      int i = png ? 8 : 12;
      while (i < file.length) {
        int header = png ? 12 : 8;
        if (i > file.length - header) throw new MalformedExif();
        long length = Integer.toUnsignedLong(b.getInt(i + (png ? 0 : 4)));
        long step = header + length + (png ? 0 : length & 1);
        if (step > file.length - i) throw new MalformedExif();
        if (ascii(file, i + (png ? 4 : 0), png ? "eXIf" : "EXIF")) {
          int at = i + 8;
          // PNG eXIf는 TIFF부터 시작한다. WebP는 Exif 접두사가 있는 파일도 허용한다.
          if (!png && ascii(file, at, "Exif\0\0")) {
            at += 6;
            length -= 6;
          }
          add(result, b, at, (int) length);
        }
        i += (int) step;
      }
    }
    return result;
  }

  private void add(List<ByteBuffer> blocks, ByteBuffer file, int at, int length) {
    if (length < 0 || at < 0 || at > file.limit() - length) throw new MalformedExif();
    if (blocks.size() >= 16
        || (long) length + blocks.stream().mapToInt(ByteBuffer::limit).sum() > MAX_EXIF_BYTES)
      throw new MalformedExif();
    blocks.add(file.slice(at, length));
  }

  private ByteBuffer gpsDirectory(ByteBuffer tiff, boolean consented) {
    if (tiff.limit() < 8) throw new MalformedExif();
    int order = Short.toUnsignedInt(tiff.getShort(0));
    if (order != 0x4949 && order != 0x4d4d) throw new MalformedExif();
    tiff.order(order == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
    if (ushort(tiff, 2) != 42) throw new MalformedExif();
    var pending = new ArrayDeque<Long>();
    pending.add(uint(tiff, 4));
    Set<Long> visited = new HashSet<>();
    ByteBuffer gps = null;
    while (!pending.isEmpty()) {
      long next = pending.removeFirst();
      if (next == 0) continue;
      if (visited.size() >= 8 || !visited.add(next)) throw new MalformedExif();
      int at = directory(tiff, next);
      int count = ushort(tiff, at);
      for (int n = 0; n < count; n++) {
        int entry = at + 2 + n * 12;
        int tag = ushort(tiff, entry);
        if (tag == 0x8769 || tag == 0xa005) {
          if (ushort(tiff, entry + 2) != 4 || uint(tiff, entry + 4) != 1) throw new MalformedExif();
          pending.add(uint(tiff, entry + 8));
        }
        if (tag == 0x8825) {
          if (!consented) throw new MediaValidationFailedException("LOCATION_METADATA_NOT_ALLOWED");
          // 미동의는 포인터 존재만으로 거부한다. GPS IFD의 좌표 값은 읽지 않는다.
          if (gps != null) throw new MalformedExif();
          // 실제 포인터 해석은 동의 확인 뒤 coordinates()에서 한다.
          gps = tiff.duplicate().order(tiff.order());
          gps.position(entry);
        }
      }
      pending.add(uint(tiff, at + 2 + count * 12));
    }
    return gps;
  }

  private MediaLocationCandidate coordinates(ByteBuffer pointer, long revision) {
    int entry = pointer.position();
    if (ushort(pointer, entry + 2) != 4 || uint(pointer, entry + 4) != 1) throw new MalformedExif();
    int at = directory(pointer, uint(pointer, entry + 8));
    // EXIF GPS IFD는 독립된 하위 IFD이며 다음 IFD 포인터는 0이어야 한다.
    if (uint(pointer, at + 2 + ushort(pointer, at) * 12) != 0) throw new MalformedExif();
    Map<Integer, Integer> tags = new HashMap<>();
    for (int n = 0; n < ushort(pointer, at); n++) {
      int e = at + 2 + n * 12;
      int tag = ushort(pointer, e);
      if (tag >= 1 && tag <= 4 && tags.put(tag, e) != null) throw new MalformedExif();
    }
    if (tags.size() != 4) return null;
    char latRef = reference(pointer, tags.get(1)), lonRef = reference(pointer, tags.get(3));
    if (latRef != 'N' && latRef != 'S' || lonRef != 'E' && lonRef != 'W') return null;
    double lat = angle(pointer, tags.get(2), 90), lon = angle(pointer, tags.get(4), 180);
    return new MediaLocationCandidate(
        latRef == 'S' ? -lat : lat, lonRef == 'W' ? -lon : lon, revision);
  }

  private double angle(ByteBuffer b, int entry, int max) {
    if (ushort(b, entry + 2) != 5 || uint(b, entry + 4) != 3) throw new MalformedExif();
    long offset = uint(b, entry + 8);
    if (offset < 8 || offset > b.limit() - 24) throw new MalformedExif();
    double[] values = new double[3];
    for (int i = 0; i < 3; i++) {
      int at = (int) offset + i * 8;
      long denominator = uint(b, at + 4);
      if (denominator == 0) throw new MalformedExif();
      values[i] = (double) uint(b, at) / denominator;
    }
    double value = values[0] + values[1] / 60 + values[2] / 3600;
    if (values[1] >= 60 || values[2] >= 60 || value > max || !Double.isFinite(value))
      throw new MalformedExif();
    return value;
  }

  private char reference(ByteBuffer b, int entry) {
    if (ushort(b, entry + 2) != 2 || uint(b, entry + 4) != 2 || b.get(entry + 9) != 0)
      throw new MalformedExif();
    return (char) (b.get(entry + 8) & 255);
  }

  private int directory(ByteBuffer b, long offset) {
    if (offset < 8 || offset > b.limit() - 2) throw new MalformedExif();
    int at = (int) offset, count = ushort(b, at);
    if (count > 256 || (long) at + 2 + count * 12 + 4 > b.limit()) throw new MalformedExif();
    return at;
  }

  private int ushort(ByteBuffer b, int at) {
    if (at < 0 || at > b.limit() - 2) throw new MalformedExif();
    return Short.toUnsignedInt(b.getShort(at));
  }

  private long uint(ByteBuffer b, int at) {
    if (at < 0 || at > b.limit() - 4) throw new MalformedExif();
    return Integer.toUnsignedLong(b.getInt(at));
  }

  private boolean ascii(byte[] file, int at, String text) {
    if (at < 0 || at > file.length - text.length()) return false;
    for (int i = 0; i < text.length(); i++) if (file[at + i] != (byte) text.charAt(i)) return false;
    return true;
  }

  private static final class MalformedExif extends RuntimeException {}
}
