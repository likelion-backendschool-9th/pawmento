import com.pawmento.media.support.ExifFixtures;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.ByteOrder;
import java.nio.file.*;
import javax.imageio.ImageIO;

/** 개인 사진 대신 기존 백엔드 fixture에 합성 EXIF만 붙인다. 좌표는 출력하지 않는다. */
public class WriteFixtures {
  public static void main(String[] args) throws Exception {
    Path directory = Path.of(args[0]);
    for (String extension : new String[] {"jpg", "png", "webp"}) {
      String mime = extension.equals("jpg") ? "image/jpeg" : "image/" + extension;
      Files.write(directory.resolve("gps-present." + extension),
          ExifFixtures.image(mime, ExifFixtures.tiff(0, 0, extension.equals("png") ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN)));
      try (var input = WriteFixtures.class.getResourceAsStream("/media/sample." + extension)) {
        Files.copy(input, directory.resolve("gps-absent." + extension));
      }
    }
    for (int size : new int[] {192, 512}) {
      var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
      var graphics = image.createGraphics();
      graphics.setColor(new Color(0xf8f6ef)); graphics.fillRect(0, 0, size, size);
      graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      graphics.setColor(new Color(0x536b48)); graphics.fillRoundRect(size/8, size/8, size*3/4, size*3/4, size/5, size/5);
      graphics.setColor(Color.WHITE); graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, size/4));
      var metrics = graphics.getFontMetrics();
      graphics.drawString("GPS", (size-metrics.stringWidth("GPS"))/2, (size-metrics.getHeight())/2+metrics.getAscent());
      graphics.dispose(); ImageIO.write(image, "png", directory.resolve("icon-"+size+".png").toFile());
    }
  }
}
