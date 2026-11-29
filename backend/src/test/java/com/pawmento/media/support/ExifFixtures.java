package com.pawmento.media.support;

import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/** 픽셀은 저장소의 실제 사진 fixture를 사용하고 EXIF 컨테이너만 테스트에서 구성한다. */
public final class ExifFixtures {
  private ExifFixtures() {}

  public static byte[] tiff(double latitude, double longitude, ByteOrder order) {
    var b = ByteBuffer.allocate(128).order(order);
    b.putShort((short) (order == ByteOrder.LITTLE_ENDIAN ? 0x4949 : 0x4d4d));
    b.putShort((short) 42).putInt(8);
    b.putShort((short) 1)
        .putShort((short) 0x8825)
        .putShort((short) 4)
        .putInt(1)
        .putInt(26)
        .putInt(0);
    b.putShort((short) 4);
    b.putShort((short) 1)
        .putShort((short) 2)
        .putInt(2)
        .put((byte) (latitude < 0 ? 'S' : 'N'))
        .put(new byte[3]);
    b.putShort((short) 2).putShort((short) 5).putInt(3).putInt(80);
    b.putShort((short) 3)
        .putShort((short) 2)
        .putInt(2)
        .put((byte) (longitude < 0 ? 'W' : 'E'))
        .put(new byte[3]);
    b.putShort((short) 4).putShort((short) 5).putInt(3).putInt(104).putInt(0);
    angle(b, latitude);
    angle(b, longitude);
    return b.array();
  }

  private static void angle(ByteBuffer b, double degrees) {
    double abs = Math.abs(degrees);
    int whole = (int) abs;
    double minutes = (abs - whole) * 60;
    int min = (int) minutes;
    b.putInt(whole)
        .putInt(1)
        .putInt(min)
        .putInt(1)
        .putInt((int) Math.round((minutes - min) * 60 * 1000000))
        .putInt(1000000);
  }

  public static byte[] image(String mime, byte[] tiff) throws IOException {
    String name =
        switch (mime) {
          case "image/jpeg" -> "sample.jpg";
          case "image/png" -> "sample.png";
          case "image/webp" -> "sample.webp";
          default -> throw new IllegalArgumentException();
        };
    byte[] original;
    try (var in = ExifFixtures.class.getResourceAsStream("/media/" + name)) {
      original = in.readAllBytes();
    }
    var out = new ByteArrayOutputStream();
    if (mime.equals("image/jpeg")) {
      out.write(original, 0, 2);
      out.write(255);
      out.write(0xe1);
      int length = tiff.length + 8;
      out.write(length >>> 8);
      out.write(length);
      out.write("Exif\0\0".getBytes(StandardCharsets.US_ASCII));
      out.write(tiff);
      out.write(original, 2, original.length - 2);
    } else if (mime.equals("image/png")) {
      out.write(original, 0, 33); // IHDR 다음 eXIf (CRC 포함)
      var data = new DataOutputStream(out);
      data.writeInt(tiff.length);
      byte[] type = "eXIf".getBytes(StandardCharsets.US_ASCII);
      data.write(type);
      data.write(tiff);
      var crc = new CRC32();
      crc.update(type);
      crc.update(tiff);
      data.writeInt((int) crc.getValue());
      out.write(original, 33, original.length - 33);
    } else {
      out.write("RIFF".getBytes(StandardCharsets.US_ASCII));
      int extra = 18 + 8 + tiff.length + (tiff.length & 1);
      out.write(
          ByteBuffer.allocate(4)
              .order(ByteOrder.LITTLE_ENDIAN)
              .putInt(original.length - 8 + extra)
              .array());
      out.write("WEBPVP8X".getBytes(StandardCharsets.US_ASCII));
      out.write(new byte[] {10, 0, 0, 0, 8, 0, 0, 0, 79, 0, 0, 39, 0, 0}); // EXIF 플래그, 80×40
      out.write(original, 12, original.length - 12);
      out.write("EXIF".getBytes(StandardCharsets.US_ASCII));
      out.write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(tiff.length).array());
      out.write(tiff);
      if ((tiff.length & 1) != 0) out.write(0);
    }
    return out.toByteArray();
  }
}
