package com.pawmento.media.adapter.out.storage;

import static org.junit.jupiter.api.Assertions.*;

import com.pawmento.media.application.exception.MediaValidationFailedException;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MpfJpegTest {
  @TempDir Path work;

  // APP1 contains the SOI and EOI of an embedded thumbnail.
  private static final byte[] PRIMARY = {
    -1, -40, -1, -31, 0, 6, -1, -40, -1, -39, -1, -38, 0, 2, 42, -1, -39
  };

  @Test
  @DisplayName("#893-S3 MPF 분리에서 EXIF 썸네일의 EOI를 건너뛰고 주 JPEG 바이트를 보존한다")
  void preservesPrimaryInBothByteOrders() throws Exception {
    for (var order : new ByteOrder[] {ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
      Path folder = Files.createDirectory(work.resolve(order.toString()));
      Path input = Files.write(folder.resolve("input"), container(order, PRIMARY.length + 90));
      var split = MpfJpeg.split(input, folder);
      assertArrayEquals(PRIMARY, Files.readAllBytes(split.primary()));
      assertArrayEquals(PRIMARY, Files.readAllBytes(split.auxiliary()));
    }
  }

  @Test
  @DisplayName("#893-S4 잘못된 MPF 경계·속성 오프셋과 보조 JPEG의 중첩 인덱스를 거부한다")
  void rejectsInvalidMpfStructure() throws Exception {
    int primarySize = PRIMARY.length + 90;
    byte[] badAttributeOffset = container(ByteOrder.BIG_ENDIAN, primarySize);
    ByteBuffer.wrap(badAttributeOffset).putInt(10 + 46, 82);

    byte[] nestedIndex = container(ByteOrder.BIG_ENDIAN, primarySize);
    ByteBuffer.wrap(nestedIndex).putInt(10 + 70, primarySize);
    var nested = new ByteArrayOutputStream();
    nested.write(nestedIndex, 0, primarySize);
    nested.write(nestedIndex, 0, primarySize);

    for (byte[] invalid : new byte[][] {
        container(ByteOrder.BIG_ENDIAN, 10), badAttributeOffset, nested.toByteArray()
    }) {
      Path input = Files.write(work.resolve("input"), invalid);
      assertThrows(MediaValidationFailedException.class, () -> MpfJpeg.split(input, work));
    }
    assertFalse(Files.exists(work.resolve("primary.jpg")));
    assertFalse(Files.exists(work.resolve("auxiliary.jpg")));
  }

  private static byte[] container(ByteOrder order, int primarySize) {
    var index = ByteBuffer.allocate(82).order(order);
    short byteOrder = (short) (order == ByteOrder.LITTLE_ENDIAN ? 0x4949 : 0x4d4d);
    index.putShort(byteOrder).putShort((short) 42).putInt(8);
    index.putShort((short) 3);
    index.putShort((short) 0xb000).putShort((short) 7).putInt(4);
    index.put(new byte[] {'0', '1', '0', '0'});
    index.putShort((short) 0xb001).putShort((short) 4).putInt(1).putInt(2);
    index.putShort((short) 0xb002).putShort((short) 7).putInt(32).putInt(50);
    index.putInt(0);
    index.putInt(0).putInt(primarySize).putInt(0).putInt(0);
    index.putInt(0).putInt(PRIMARY.length).putInt(PRIMARY.length + 90 - 10).putInt(0);
    var file = new ByteArrayOutputStream();
    file.write(PRIMARY, 0, 2);
    file.writeBytes(new byte[] {-1, -30, 0, 88, 'M', 'P', 'F', 0});
    file.writeBytes(index.array());
    file.write(PRIMARY, 2, PRIMARY.length - 2);
    file.writeBytes(PRIMARY);
    return file.toByteArray();
  }
}
