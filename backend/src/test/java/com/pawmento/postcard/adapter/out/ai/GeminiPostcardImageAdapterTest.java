package com.pawmento.postcard.adapter.out.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.pawmento.postcard.application.exception.PostcardGenerationFailedException;
import com.pawmento.postcard.application.port.out.PostcardImageRequest;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

@ExtendWith(OutputCaptureExtension.class)
class GeminiPostcardImageAdapterTest {
  private static final String URL = "https://generativelanguage.googleapis.com/v1beta/interactions";
  private static final String KEY = "test-key";
  private static final String MODEL = "gemini-nano-banana-2.1";
  private static final String EXTERNAL_TEXT = "gemini-response-body-marker";
  private static final byte[] JPEG = encode("jpg", 12, 8);

  @Test
  @DisplayName("#797-S1 글과 선택한 사진으로 1K 가로 그림을 요청하고 마지막 그림과 실제 형식을 돌려준다")
  void sendsInputsAndReturnsImage() {
    var builder = RestClient.builder();
    var server = MockRestServiceServer.bindTo(builder).build();
    var adapter = new GeminiPostcardImageAdapter(new GeminiImageProperties(KEY, MODEL), builder);
    byte[] photo = encode("jpg", 512, 384);
    byte[] png = encode("png", 12, 8);
    String diary = "바닷가에서 노을을 보며 산책했다";
    String responseWithDrafts = """
        {"status":"completed","steps":[
          {"type":"user_input","content":[{"type":"image","mime_type":"image/jpeg","data":"%1$s"}]},
          {"type":"thought","summary":[{"type":"image","mime_type":"image/png","data":"%2$s"}]},
          {"type":"model_output","content":[
            {"type":"image","mime_type":"image/png","data":"%2$s"},
            {"type":"image","mime_type":"image/jpg","data":"%3$s"},
            {"type":"text","text":"%4$s"}
          ]}
        ]}
        """.formatted(
            Base64.getEncoder().encodeToString(photo),
            Base64.getEncoder().encodeToString(png),
            Base64.getEncoder().encodeToString(JPEG),
            EXTERNAL_TEXT);

    server.expect(requestTo(URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(header("x-goog-api-key", KEY))
        .andExpect(header("Api-Revision", "2026-05-20"))
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.model").value(MODEL))
        .andExpect(jsonPath("$.store").value(false))
        .andExpect(jsonPath("$.response_format.type").value("image"))
        .andExpect(jsonPath("$.response_format.aspect_ratio").value("3:2"))
        .andExpect(jsonPath("$.response_format.image_size").value("1K"))
        .andExpect(jsonPath("$.input.length()").value(2))
        .andExpect(jsonPath("$.input[0].type").value("text"))
        .andExpect(jsonPath("$.input[0].text").value(allOf(
            containsString(diary),
            containsString("The main subject is a dog."),
            containsString("빨간 목줄"),
            containsString("image 0"),
            containsString("Do not draw any text from the photo, including name tags."))))
        .andExpect(jsonPath("$.input[1].type").value("image"))
        .andExpect(jsonPath("$.input[1].mime_type").value("image/jpeg"))
        .andExpect(jsonPath("$.input[1].data").value(Base64.getEncoder().encodeToString(photo)))
        .andRespond(withSuccess(responseWithDrafts, MediaType.APPLICATION_JSON));
    server.expect(requestTo(URL))
        .andExpect(method(HttpMethod.POST))
        .andExpect(jsonPath("$.input.length()").value(1))
        .andExpect(jsonPath("$.input[0].type").value("text"))
        .andExpect(jsonPath("$.input[0].text").value(containsString(diary)))
        .andRespond(withSuccess(imageJson("image/png", png), MediaType.APPLICATION_JSON));

    var image = adapter.generate(new PostcardImageRequest(null, diary, "빨간 목줄", "DOG", photo));
    assertThat(image.contentType()).isEqualTo("image/jpeg");
    assertThat(image.bytes()).isEqualTo(JPEG);

    var imageWithoutPhoto = adapter.generate(new PostcardImageRequest(null, diary, null, "DOG", null));
    assertThat(imageWithoutPhoto.contentType()).isEqualTo("image/png");
    assertThat(imageWithoutPhoto.bytes()).isEqualTo(png);
    server.verify();
  }

  @Test
  @DisplayName("#797-S2 Gemini 생성기를 선택하고 API 키를 비워 두면 시작에 실패한다")
  void missingApiKeyFailsAtStartup() {
    new ApplicationContextRunner()
        .withUserConfiguration(GeminiPostcardImageAdapter.class)
        .withPropertyValues("pawmento.postcard.generator=gemini", "pawmento.postcard.gemini.api-key=")
        .run(context -> {
          assertThat(context).hasFailed();
          assertThat(context.getStartupFailure())
              .hasRootCauseInstanceOf(IllegalStateException.class)
              .hasStackTraceContaining("pawmento.postcard.generator=gemini에는 GEMINI_API_KEY가 필요합니다.");
        });
  }

  @Test
  @DisplayName("#797-S3 [외부] 실패 응답은 재시도 없이 생성 실패로 바꾸고 키와 본문을 남기지 않는다")
  void invalidResponsesFailWithoutSecrets(CapturedOutput output) {
    String errorBody = "{\"error\":\"" + EXTERNAL_TEXT + " " + KEY + "\"}";
    String textOnlyBody = """
        {"status":"completed","steps":[{"type":"model_output","content":[{"type":"text","text":"%s"}]}]}
        """.formatted(EXTERNAL_TEXT);
    String jpegData = Base64.getEncoder().encodeToString(JPEG);
    String inputImageOnlyBody = """
        {"status":"completed","steps":[
          {"type":"user_input","content":[{"type":"image","mime_type":"image/jpeg","data":"%s"}]},
          {"type":"model_output","content":[{"type":"text","text":"%s"}]}
        ]}
        """.formatted(jpegData, EXTERNAL_TEXT);
    byte[] cutJpeg = Arrays.copyOf(JPEG, JPEG.length - 2);
    record Failure(String name, HttpStatus status, String body, String message) {}
    var failures = List.of(
        new Failure("요청 한도", HttpStatus.TOO_MANY_REQUESTS, errorBody, "gemini status 429"),
        new Failure("서버 오류", HttpStatus.INTERNAL_SERVER_ERROR, errorBody, "gemini status 500"),
        new Failure("텍스트 출력", HttpStatus.OK, textOnlyBody, "gemini response has no image"),
        new Failure("깨진 base64", HttpStatus.OK,
            imageJson("completed", "image/jpeg", "!" + EXTERNAL_TEXT), "gemini image is not base64"),
        new Failure("알 수 없는 바이트", HttpStatus.OK,
            imageJson("image/jpeg", new byte[] {1, 2, 3, 4, 5}), "gemini image format is unknown"),
        new Failure("잘린 JPEG", HttpStatus.OK, imageJson("image/jpeg", cutJpeg), "gemini image is broken"),
        new Failure("미완료 응답의 그림", HttpStatus.OK,
            imageJson("incomplete", "image/jpeg", jpegData), "gemini status is not completed"),
        new Failure("입력 사진만 있는 응답", HttpStatus.OK, inputImageOnlyBody, "gemini response has no image"));

    var request = new PostcardImageRequest(null, "산책", null, "DOG", null);
    for (var failure : failures) {
      var builder = RestClient.builder();
      var server = MockRestServiceServer.bindTo(builder).build();
      var adapter = new GeminiPostcardImageAdapter(new GeminiImageProperties(KEY, MODEL), builder);
      server.expect(requestTo(URL))
          .andRespond(withStatus(failure.status()).contentType(MediaType.APPLICATION_JSON).body(failure.body()));

      assertThatThrownBy(() -> adapter.generate(request))
          .as("응답=%s", failure.name())
          .isInstanceOf(PostcardGenerationFailedException.class)
          .hasMessage(failure.message())
          .hasNoCause();
      server.verify();
    }

    assertThat(output.getAll()).doesNotContain(KEY, EXTERNAL_TEXT, "incomplete");
    for (var failure : failures)
      assertThat(output.getAll()).as("응답=%s", failure.name())
          .contains(failure.message()).doesNotContain(failure.body().strip());
  }

  @Test
  @DisplayName("#512-S2 사진이 없으면 참조 사진 없이 종으로만 그리게 한다")
  void withoutPhotoUsesSpecies() {
    String prompt = GeminiPostcardImageAdapter.prompt(
        new PostcardImageRequest(null, null, "창가에서 낮잠", "CAT", null));

    assertThat(prompt).contains("The main subject is a cat.").doesNotContain("breed", "image 0");
  }

  @Test
  @DisplayName("#85-S18 새 동물 종류와 기존 OTHER는 엽서 프롬프트에서 영어 기본 표현을 쓴다")
  void nonDogOrCatUsesGenericAnimal() {
    for (String species : List.of("BIRD", "CUSTOM", "OTHER")) {
      String prompt = GeminiPostcardImageAdapter.prompt(
          new PostcardImageRequest(null, null, null, species, null));
      assertThat(prompt).as(species).contains("The main subject is a pet animal.").doesNotContain(species);
    }
  }

  @Test
  @DisplayName("#103-S7 [경계] 긴 일기 글은 프롬프트에서 자르되 두 칸 문자를 반으로 나누지 않는다")
  void longContentIsClippedSafely() {
    String content = "a".repeat(GeminiPostcardImageAdapter.MAX_CONTENT_LENGTH - 1) + "🐶" + "b".repeat(10);
    String prompt = GeminiPostcardImageAdapter.prompt(
        new PostcardImageRequest(null, content, null, "DOG", null));

    assertThat(prompt).doesNotContain("bbb").contains("aaa\"");
    assertThat(prompt.chars().filter(c -> Character.isSurrogate((char) c)).count()).isZero();
  }

  @Test
  @DisplayName("#125-S4 질문 답변 엽서는 프롬프트에 질문 전체(큰따옴표는 작은따옴표)와 답변 앞 1,000자를 따로 넣고 일기 문구를 넣지 않는다")
  void questionAnswerPromptSeparatesQuestionAndClippedAnswer() {
    String question = "\"산책\"하면 떠오르는 곳은?";
    String answer = "가".repeat(1000) + "나".repeat(2000);
    String prompt = GeminiPostcardImageAdapter.prompt(
        new PostcardImageRequest(question, answer, null, "DOG", null));

    assertThat(prompt)
        .contains("Paint this moment from the owner's answer to the question \"'산책'하면 떠오르는 곳은?\": \""
            + "가".repeat(1000) + "\"")
        .doesNotContain("나", "owner's diary");
  }

  private static String imageJson(String mimeType, byte[] bytes) {
    return imageJson("completed", mimeType, Base64.getEncoder().encodeToString(bytes));
  }

  private static String imageJson(String status, String mimeType, String data) {
    return """
        {"status":"%s","steps":[
          {"type":"thought"},
          {"type":"model_output","content":[
            {"type":"text","text":"%s"},
            {"type":"image","mime_type":"%s","data":"%s"}
          ]}
        ]}
        """.formatted(status, EXTERNAL_TEXT, mimeType, data);
  }

  private static byte[] encode(String format, int width, int height) {
    try {
      var out = new ByteArrayOutputStream();
      ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
