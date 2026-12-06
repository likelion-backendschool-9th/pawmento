package com.pawmento.postcard.adapter.out.ai;

import com.pawmento.postcard.application.exception.PostcardGenerationFailedException;
import com.pawmento.postcard.application.port.out.GeneratePostcardImagePort;
import com.pawmento.postcard.application.port.out.GeneratedPostcardImage;
import com.pawmento.postcard.application.port.out.PostcardImageRequest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Map;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Component
@ConditionalOnProperty(name = "pawmento.postcard.generator", havingValue = "gemini")
@EnableConfigurationProperties(GeminiImageProperties.class)
public class GeminiPostcardImageAdapter implements GeneratePostcardImagePort {
  static final int MAX_CONTENT_LENGTH = 1000;
  private static final String BASE_URL = "https://generativelanguage.googleapis.com";
  private static final Logger log = LoggerFactory.getLogger(GeminiPostcardImageAdapter.class);
  private static final ObjectMapper JSON = new ObjectMapper();

  private final GeminiImageProperties properties;
  private final RestClient restClient;

  @Autowired
  GeminiPostcardImageAdapter(GeminiImageProperties properties) {
    this(properties, builderWithTimeouts());
  }

  GeminiPostcardImageAdapter(GeminiImageProperties properties, RestClient.Builder builder) {
    if (properties.apiKey().isBlank())
      throw new IllegalStateException(
          "pawmento.postcard.generator=gemini에는 GEMINI_API_KEY가 필요합니다.");
    this.properties = properties;
    this.restClient = builder.baseUrl(BASE_URL).build();
  }

  private static RestClient.Builder builderWithTimeouts() {
    var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    var requestFactory = new JdkClientHttpRequestFactory(client);
    requestFactory.setReadTimeout(Duration.ofSeconds(60));
    return RestClient.builder().requestFactory(requestFactory);
  }

  @Override
  public String name() {
    return "gemini";
  }

  @Override
  public GeneratedPostcardImage generate(PostcardImageRequest request) {
    var input = new ArrayList<Map<String, String>>();
    input.add(Map.of("type", "text", "text", prompt(request)));
    if (request.photoJpeg() != null)
      input.add(
          Map.of(
              "type", "image",
              "mime_type", "image/jpeg",
              "data", Base64.getEncoder().encodeToString(request.photoJpeg())));

    // RestClient가 디버그 로그에 일기와 사진을 적지 않도록 JSON 바이트를 넘긴다.
    byte[] body =
        JSON.writeValueAsBytes(
            Map.of(
                "model", properties.model(),
                "input", input,
                "response_format", Map.of("type", "image", "aspect_ratio", "3:2", "image_size", "1K"),
                "store", false));
    try {
      return restClient
          .post()
          .uri("/v1beta/interactions")
          .header("x-goog-api-key", properties.apiKey())
          .header("Api-Revision", "2026-05-20")
          .contentType(MediaType.APPLICATION_JSON)
          .body(body)
          .exchange(
              (httpRequest, response) -> {
                var status = response.getStatusCode();
                if (!status.is2xxSuccessful()) throw failed("gemini status " + status.value());
                return toImage(response.bodyTo(JsonNode.class));
              });
    } catch (RestClientException e) {
      throw failed("gemini call failed: " + e.getClass().getSimpleName());
    }
  }

  private static GeneratedPostcardImage toImage(JsonNode body) {
    if (body == null || !"completed".equals(body.path("status").stringValue("")))
      throw failed("gemini status is not completed");

    JsonNode lastImage = null;
    JsonNode steps = body.path("steps");
    if (steps.isArray()) {
      for (JsonNode step : steps) {
        if (!"model_output".equals(step.path("type").stringValue(""))) continue;
        JsonNode content = step.path("content");
        if (!content.isArray()) continue;
        for (JsonNode block : content)
          if ("image".equals(block.path("type").stringValue(""))) lastImage = block;
      }
    }
    if (lastImage == null) throw failed("gemini response has no image");
    return decodeImage(lastImage);
  }

  private static GeneratedPostcardImage decodeImage(JsonNode image) {
    JsonNode data = image.path("data");
    if (!data.isString() || data.asString().isBlank()) throw failed("gemini image has no data");

    byte[] bytes;
    try {
      bytes = Base64.getDecoder().decode(data.asString());
    } catch (IllegalArgumentException e) {
      throw failed("gemini image is not base64");
    }

    String contentType = contentType(bytes);
    if (contentType == null) throw failed("gemini image format is unknown");
    if (!complete(bytes, contentType)) throw failed("gemini image is broken");
    return new GeneratedPostcardImage(bytes, contentType);
  }

  // 고정 문구와 상태 코드만 남긴다. 외부 예외에는 응답 본문이 들어갈 수 있다.
  private static PostcardGenerationFailedException failed(String reason) {
    log.warn("Postcard image generation failed: {}", reason);
    return new PostcardGenerationFailedException(reason);
  }

  // 프롬프트는 영어 지시문에 사용자의 글을 따옴표로 넣는다. 글자·워터마크가 그림에 들어가지 않게 한다.
  static String prompt(PostcardImageRequest r) {
    var p = new StringBuilder();
    p.append("A soft hand-painted watercolor illustration for a landscape postcard. ");
    p.append("The main subject is a ").append(animal(r.species())).append(". ");
    if (r.photoJpeg() != null)
      p.append("Make the animal look like the pet in image 0: same fur color, markings and face. ")
          .append("Do not copy the photo's background. ")
          .append("Do not draw any text from the photo, including name tags. ");
    // 질문이 있으면 질문 답변 엽서다. 질문은 자르지 않고, 답변만 앞 1,000자로 자른다
    if (r.question() != null && !r.question().isBlank()) {
      String answer = r.content() == null || r.content().isBlank() ? "" : clip(r.content());
      p.append("Paint this moment from the owner's answer to the question \"")
          .append(r.question().replace('"', '\''))
          .append("\": \"")
          .append(answer)
          .append("\". ");
    } else if (r.content() != null && !r.content().isBlank())
      p.append("Paint this moment from the owner's diary: \"").append(clip(r.content())).append("\". ");
    if (r.note() != null && !r.note().isBlank())
      p.append("More about the moment: \"").append(clip(r.note())).append("\". ");
    p.append("Warm gentle light, paper texture, cozy and heartfelt mood. ");
    p.append("No text, no letters, no watermark, no border.");
    return p.toString();
  }

  private static String animal(String species) {
    if ("DOG".equals(species)) return "dog";
    if ("CAT".equals(species)) return "cat";
    return "pet animal";
  }

  private static String clip(String text) {
    String s = text.strip().replace('"', '\'');
    if (s.length() <= MAX_CONTENT_LENGTH) return s;
    // 이모지처럼 두 칸을 쓰는 문자를 반으로 자르지 않는다
    int end = Character.isHighSurrogate(s.charAt(MAX_CONTENT_LENGTH - 1)) ? MAX_CONTENT_LENGTH - 1 : MAX_CONTENT_LENGTH;
    return s.substring(0, end);
  }

  // 끝까지 열어 확인할 수 있는 PNG·JPEG만 받는다(기본 ImageIO는 WebP를 읽지 못한다)
  private static String contentType(byte[] b) {
    if (b.length > 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G')
      return "image/png";
    if (b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF)
      return "image/jpeg";
    return null;
  }

  // 끝 표시(PNG IEND, JPEG EOI)가 있고 실제로 열리는지 본다. 잘린 JPEG는 열려도 아랫부분이 비어 있어 끝 표시를 따로 본다
  private static boolean complete(byte[] b, String contentType) {
    boolean ended =
        "image/png".equals(contentType)
            ? endsWith(b, new byte[] {'I', 'E', 'N', 'D', (byte) 0xAE, 0x42, 0x60, (byte) 0x82})
            : endsWith(b, new byte[] {(byte) 0xFF, (byte) 0xD9});
    if (!ended) return false;
    try {
      BufferedImage image = ImageIO.read(new ByteArrayInputStream(b));
      return image != null && image.getWidth() > 0 && image.getHeight() > 0;
    } catch (IOException | RuntimeException e) {
      return false;
    }
  }

  private static boolean endsWith(byte[] b, byte[] tail) {
    if (b.length < tail.length) return false;
    for (int i = 0; i < tail.length; i++)
      if (b[b.length - tail.length + i] != tail[i]) return false;
    return true;
  }
}
