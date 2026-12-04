package com.pawmento.media;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.jayway.jsonpath.JsonPath;
import com.pawmento.TestcontainersConfiguration;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.global.exception.StateConflictException;
import com.pawmento.global.security.AccessTokenCookie;
import com.pawmento.media.adapter.out.persistence.MediaValidationJobJpaRepository;
import com.pawmento.media.adapter.out.storage.BoundedMediaProcess;
import com.pawmento.media.adapter.out.storage.MediaParserProperties;
import com.pawmento.media.adapter.out.storage.VolumeMediaUploadAdapter;
import com.pawmento.media.application.exception.MediaProcessUnavailableException;
import com.pawmento.media.application.exception.MediaProcessUnavailableException.Reason;
import com.pawmento.media.application.exception.MediaStorageUnavailableException;
import com.pawmento.media.application.exception.MediaValidationFailedException;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.MediaLocationConsent;
import com.pawmento.media.domain.exception.InvalidMediaException;
import com.pawmento.media.domain.exception.UnsupportedMediaFormatException;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import jakarta.servlet.http.Cookie;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false",
      "pawmento.report.snapshot-images.enabled=true"
    })
@AutoConfigureMockMvc
class MediaUploadScenarioTest {
  private static final Path ROOT =
      Path.of(System.getProperty("java.io.tmpdir"), "pawmento-media-scenario-" + UUID.randomUUID());

  @DynamicPropertySource
  static void storage(DynamicPropertyRegistry r) {
    r.add("pawmento.media.root", ROOT::toString);
    r.add("spring.servlet.multipart.location", () -> ROOT.resolve("tmp/multipart").toString());
  }

  @Autowired MockMvc mvc;
  @Autowired PetRegistrationPhotos registrationPhotos;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired SignUpTokens signUpTokens;
  @Autowired MediaValidationJobJpaRepository jobs;
  @Autowired CreateMediaUploadUseCase createUseCase;
  @Autowired UploadMediaContentUseCase uploadUseCase;
  @Autowired VolumeMediaUploadAdapter volume;
  @LocalServerPort int port;
  @Autowired ProcessMediaWorkUseCase worker;
  @Autowired com.pawmento.media.adapter.out.storage.MediaParserProperties parserProperties;

  @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
  com.pawmento.media.adapter.out.storage.BoundedMediaProcess parserProcess;

  @Autowired CleanupMediaUseCase cleanupUseCase;
  @Autowired com.pawmento.media.application.service.MediaWorkTransactions workTransactions;
  @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
  @Autowired com.pawmento.media.application.port.out.LoadMediaAssetPort assets;
  @Autowired com.pawmento.media.application.port.out.CollectMediaOrphansPort orphans;

  @BeforeEach
  void isolateWork() {
    jobs.deleteAll();
  }

  record Owner(Cookie cookie, Long memberId, Long petId) {}

  @AfterAll
  static void clean() throws Exception {
    if (Files.exists(ROOT))
      try (var files = Files.walk(ROOT)) {
        for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
      }
  }

  @Test
  @DisplayName("#33-S1 소유자 세션·multipart 수신·PROCESSING과 검증 작업은 함께 저장된다")
  void receive() throws Exception {
    Owner a = owner();
    long id = session(a, "image/png", 3);
    upload(a, id, new byte[] {1, 2, 3})
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("PROCESSING"))
        .andExpect(jsonPath("$.temporaryStorageKey").doesNotExist())
        .andExpect(jsonPath("$.sha256").doesNotExist());
    assertThat(jobs.findById(id)).isPresent();
    assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo("PENDING");
    assertThat(assets.findById(id).orElseThrow().getReceivedSizeBytes()).isEqualTo(3);
    mvc.perform(get(path(a, id)).cookie(a.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PROCESSING"));
    upload(a, id, new byte[] {9, 9, 9}).andExpect(status().isConflict());
  }

  @Test
  @DisplayName("#33-S2 미인증·다른 소유자·다른 반려동물의 세션과 파일 접근을 거부한다")
  void access() throws Exception {
    Owner a = owner(), other = owner();
    long id = session(a, "audio/webm", 3);
    mvc.perform(
            post("/api/v1/media/uploads?petId=" + a.petId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("image/png", 3)))
        .andExpect(status().isUnauthorized());
    mvc.perform(
            post("/api/v1/media/uploads?petId=" + a.petId())
                .cookie(other.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("image/png", 3)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"))
        .andExpect(jsonPath("$.message").value("권한이 없습니다."));
    mvc.perform(get(path(a, id)).cookie(other.cookie())).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/media/" + id + "?petId=" + other.petId()).cookie(other.cookie()))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/media/" + id + "?petId=" + other.petId()).cookie(a.cookie()))
        .andExpect(status().isForbidden());
    mvc.perform(
            multipart(path(a, id, "/content"))
                .file(new MockMultipartFile("file", "a", null, new byte[] {1, 2, 3}))
                .cookie(other.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isForbidden());
    assertThat(jobs.findById(id)).isEmpty();
    mvc.perform(get(path(a, id)).cookie(a.cookie()))
        .andExpect(jsonPath("$.status").value("PENDING"));
  }

  private void assertInvalidSessionRequests(Owner a) throws Exception {
    create(a, "video/mp4", 3).andExpect(status().isUnsupportedMediaType());
    create(a, "image/png", 0).andExpect(status().isBadRequest());
    create(a, "image/png", 15728641).andExpect(status().isPayloadTooLarge());
    mvc.perform(
            post("/api/v1/media/uploads?petId=" + a.petId())
                .cookie(a.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    body("image/png", 3)
                        .replace(
                            "}",
                            ",\"locationConsent\":{\"granted\":true,\"policyVersion\":\"unconfirmed\"}}")))
        .andExpect(status().isBadRequest());
  }

  private void assertDeclaredFormats() {
    var now = Instant.parse("2026-11-17T00:00:00Z");
    for (String mime : List.of("video/mp4", "text/html", "image/svg+xml"))
      assertThatThrownBy(
              () ->
                  MediaAsset.create(
                      1L,
                      2L,
                      "DIARY_ATTACHMENT",
                      "x",
                      mime,
                      1,
                      "12345678-1234-1234-1234-123456789abc",
                      now))
          .as("%s", mime)
          .isInstanceOf(UnsupportedMediaFormatException.class);
    assertThat(
            MediaAsset.create(
                    1L,
                    2L,
                    "QUESTION_ANSWER_ATTACHMENT",
                    "녹음.webm",
                    "audio/webm;codecs=opus",
                    1,
                    "12345678-1234-1234-1234-123456789abc",
                    now)
                .getMediaType())
        .isEqualTo(com.pawmento.media.domain.MediaType.AUDIO);
  }

  @Test
  @DisplayName("#33-S13 허용된 정책 버전의 사진별 동의를 기록하고 기본 미동의를 보관한다")
  void versionedConsentAndDefaultNoConsent() throws Exception {
    Owner a = owner();
    for (String consent :
        List.of(
            "{\"granted\":true}",
            "{\"granted\":true,\"policyVersion\":\"diary-photo-location-v1\"}",
            "{\"granted\":true,\"policyVersion\":\"diary-photo-location-v2\"}")) {
      var result =
          mvc.perform(
              post("/api/v1/media/uploads?petId=" + a.petId())
                  .cookie(a.cookie())
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      body("image/png", 3).replace("}", ",\"locationConsent\":" + consent + "}")));
      if (consent.contains("diary-photo-location-v2")) {
        var response = result.andExpect(status().isCreated()).andReturn();
        var stored = assets.findById(number(response, "$.assetId")).orElseThrow();
        assertThat(stored.getLocationConsent().granted()).isTrue();
        assertThat(stored.getLocationConsent().policyVersion())
            .isEqualTo("diary-photo-location-v2");
      } else result.andExpect(status().isBadRequest());
    }
    assertThat(
            jdbc.queryForObject(
                "select count(*) from media_assets where pet_id=? and purpose='DIARY_ATTACHMENT'",
                Long.class, a.petId()))
        .isEqualTo(1);
    for (String consent :
        List.of("", ",\"locationConsent\":{\"granted\":false,\"policyVersion\":\"ignored\"}")) {
      var result =
          mvc.perform(
                  post("/api/v1/media/uploads?petId=" + a.petId())
                      .cookie(a.cookie())
                      .contentType(MediaType.APPLICATION_JSON)
                      .content(body("image/png", 3).replace("}", consent + "}")))
              .andExpect(status().isCreated())
              .andExpect(jsonPath("$.locationConsent").doesNotExist())
              .andExpect(jsonPath("$.locationConsentPolicyVersion").doesNotExist())
              .andReturn();
      assertThat(assets.findById(number(result, "$.assetId")).orElseThrow().getLocationConsent())
          .isEqualTo(com.pawmento.media.domain.MediaLocationConsent.none());
    }

    var now = Instant.parse("2026-11-29T00:00:00Z");
    for (String version : new String[] {null, "", "unconfirmed", "diary-photo-location-v1"})
      assertThatThrownBy(() -> MediaLocationConsent.grant(version, now))
          .as("정책 버전 %s", version)
          .isInstanceOf(InvalidMediaException.class);
    var granted = MediaLocationConsent.grant(MediaLocationConsent.POLICY_VERSION, now);
    assertThat(granted)
        .isEqualTo(new MediaLocationConsent(true, "diary-photo-location-v2", now, null, 1));
    assertThat(MediaLocationConsent.none())
        .isEqualTo(new MediaLocationConsent(false, null, null, null, 0));
  }

  @Test
  @DisplayName("#33-S15 multipart 파일은 하나만 받고 초과 전송은 임시 파일 없이 거부한다")
  void oneFile() throws Exception {
    Owner a = owner();
    long id = session(a, "audio/webm", 3);
    mvc.perform(
            multipart(path(a, id, "/content"))
                .file(new MockMultipartFile("file", "a", null, new byte[] {1}))
                .file(new MockMultipartFile("file", "b", null, new byte[] {2}))
                .cookie(a.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            multipart(path(a, id, "/content"))
                .file(new MockMultipartFile("wrong", "a", null, new byte[] {1}))
                .cookie(a.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isBadRequest());
    mvc.perform(get(path(a, id)).cookie(a.cookie()))
        .andExpect(jsonPath("$.status").value("PENDING"));

    long oversizedId = session(a, "image/png", 3);
    long before = fileCount();
    upload(a, oversizedId, new byte[15728641]).andExpect(status().isPayloadTooLarge());
    assertThat(fileCount()).isEqualTo(before);
    assertThat(jobs.findById(oversizedId)).isEmpty();
  }

  @Test
  @DisplayName("#33-S16 크기 불일치와 수신 중단은 REJECTED로 보존하고 부분 파일과 검증 작업을 남기지 않는다")
  void mismatch() throws Exception {
    Owner a = owner();
    long id = session(a, "image/png", 3);
    long before = fileCount();
    upload(a, id, new byte[] {1, 2}).andExpect(status().isBadRequest());
    mvc.perform(get(path(a, id)).cookie(a.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("REJECTED"));
    assertThat(fileCount()).isEqualTo(before);
    assertThat(jobs.findById(id)).isEmpty();
    assertThat(assets.findById(id).orElseThrow().isTemporaryFileDeleted()).isTrue();
    // 성공적으로 파일을 정리한 실패 세션은 새 세션 건수 제한을 차지하지 않는다.
    for (int i = 0; i < 5; i++) session(a, "audio/webm", 3);

    Owner interruptedOwner = owner();
    long interruptedId = session(interruptedOwner, "image/png", 3);
    String key = assets.findById(interruptedId).orElseThrow().getTemporaryStorageKey();
    InputStream broken =
        new InputStream() {
          int calls;

          @Override
          public int read(byte[] b, int off, int len) throws IOException {
            if (calls++ == 0) {
              b[off] = 1;
              return 1;
            }
            throw new IOException("interrupted");
          }

          @Override
          public int read() throws IOException {
            throw new IOException("interrupted");
          }
        };
    assertThatThrownBy(
            () ->
                uploadUseCase.upload(
                    new UploadMediaContentCommand(
                        interruptedOwner.memberId(),
                        interruptedOwner.petId(),
                        interruptedId,
                        broken)))
        .isInstanceOf(MediaStorageUnavailableException.class)
        .hasCauseInstanceOf(IOException.class);
    var interruptedAsset = assets.findById(interruptedId).orElseThrow();
    assertThat(interruptedAsset.getStatus().name()).isEqualTo("REJECTED");
    assertThat(interruptedAsset.isTemporaryFileDeleted()).isTrue();
    assertThat(ROOT.resolve("tmp/uploads").resolve(key + ".upload")).doesNotExist();
    assertThat(jobs.findById(interruptedId)).isEmpty();
  }

  @Test
  @DisplayName("#33-S4 같은 세션을 동시에 수신해도 하나만 PROCESSING으로 진행한다")
  void concurrentUpload() throws Exception {
    Owner a = owner();
    long id = session(a, "audio/webm", 3);
    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<Integer>> results = new ArrayList<>();
      for (int i = 0; i < 2; i++)
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  return upload(a, id, new byte[] {1, 2, 3}).andReturn().getResponse().getStatus();
                }));
      start.countDown();
      List<Integer> codes = new ArrayList<>();
      for (var f : results) codes.add(f.get(20, TimeUnit.SECONDS));
      assertThat(codes).containsExactlyInAnyOrder(202, 409);
      assertThat(jobs.findById(id)).isPresent();
    } finally {
      pool.shutdownNow();
    }

    // 수신 경합을 지난 뒤에도 저장소가 이미 기록한 같은 키를 바꿀 수 없어야 한다.
    String key = UUID.randomUUID().toString();
    var receipt =
        volume.store(key, new ByteArrayInputStream("abc".getBytes(StandardCharsets.UTF_8)), 10);
    assertThat(receipt.sha256())
        .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad");
    assertThatThrownBy(
            () ->
                volume.store(
                    key, new ByteArrayInputStream("def".getBytes(StandardCharsets.UTF_8)), 10))
        .isInstanceOf(MediaStorageUnavailableException.class);
    assertThat(Files.readString(ROOT.resolve("tmp/uploads").resolve(key + ".upload")))
        .isEqualTo("abc");
    volume.delete(key);
    volume.delete(key);
    assertThat(ROOT.resolve("tmp/uploads").resolve(key + ".upload")).doesNotExist();
  }

  @Test
  @DisplayName("#33-S4 [동시성] 동시 세션 생성이 업로더 미완료 파일 5개 제한을 우회하지 못한다")
  void concurrentQuota() throws Exception {
    Owner a = owner();
    ExecutorService pool = Executors.newFixedThreadPool(6);
    CountDownLatch start = new CountDownLatch(1);
    try {
      List<Future<Boolean>> results = new ArrayList<>();
      for (int i = 0; i < 6; i++)
        results.add(
            pool.submit(
                () -> {
                  start.await();
                  try {
                    createUseCase.create(
                        new CreateMediaUploadCommand(
                            a.memberId(),
                            a.petId(),
                            "DIARY_ATTACHMENT",
                            "a.png",
                            "image/png",
                            3,
                            false));
                    return true;
                  } catch (StateConflictException e) {
                    return false;
                  }
                }));
      start.countDown();
      int accepted = 0;
      for (var f : results) if (f.get(30, TimeUnit.SECONDS)) accepted++;
      assertThat(accepted).isEqualTo(5);
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("#33-S17 실제 HTTP에서 인증·헤더·Origin·소유권 검사가 multipart 파싱보다 먼저다")
  void guardBeforeParsing() throws Exception {
    Owner a = owner(), other = owner();
    long id = session(a, "image/png", 3);
    String url = "http://localhost:" + port + path(a, id, "/content");
    // 이 본문은 multipart로 파싱하면 400이어야 한다. 앞단 거부가 먼저 나와야 한다.
    assertThat(raw(url, null, null, null).statusCode()).isEqualTo(401);
    assertThat(raw(url, a.cookie(), null, "http://localhost:" + port).statusCode()).isEqualTo(403);
    assertThat(raw(url, a.cookie(), "1", "http://elsewhere.invalid").statusCode()).isEqualTo(403);
    var rejected = raw(url, other.cookie(), "1", "http://localhost:" + port);
    assertThat(rejected.statusCode()).isEqualTo(403);
    assertThat(JsonPath.<String>read(rejected.body(), "$.code")).isEqualTo("FORBIDDEN");
    assertThat(JsonPath.<String>read(rejected.body(), "$.message")).isEqualTo("권한이 없습니다.");
    assertThat(jobs.findById(id)).isEmpty();
    assertThat(raw(url, a.cookie(), "1", "http://localhost:" + port).statusCode()).isEqualTo(400);
    mvc.perform(get(path(a, id)).cookie(a.cookie()))
        .andExpect(jsonPath("$.status").value("PENDING"));

    // 생성·조회·삭제의 대표 입력과, 가드가 직접 읽는 틀린 쿼리를 각각 확인한다.
    String base = "/api/v1/media/" + id;
    mvc.perform(
            post("/api/v1/media/uploads")
                .cookie(a.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("image/png", 3)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"))
        .andExpect(jsonPath("$.message").isNotEmpty());
    mvc.perform(get(base).cookie(a.cookie()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"));
    mvc.perform(delete(base).cookie(a.cookie()))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"));
    for (String query :
        List.of(
            "",
            "petId=1&petId=2",
            "petId=0",
            "petId=-1",
            "petId=abc",
            "petId=%XX",
            "petId=1&%70etId=2")) {
      mvc.perform(
              multipart(base + "/content")
                  .file(new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3}))
                  .cookie(a.cookie())
                  .header("Origin", "http://localhost")
                  .header("X-Pawmento-Upload", "1")
                  .with(
                      request -> {
                        request.setQueryString(query);
                        return request;
                      }))
          .andExpect(
              result ->
                  assertThat(result.getResponse().getStatus())
                      .as("query=%s", query)
                      .isEqualTo(400))
          .andExpect(jsonPath("$.code").value("VALIDATION"))
          .andExpect(
              jsonPath("$.message")
                  .value(
                      query.isEmpty()
                          // petId 없음은 반려동물 없는 요청으로 읽고, 다이어리 자산이라 빠뜨린 값으로 거절한다 (#361-S9)
                          ? "회원과 반려동물 정보가 필요합니다."
                          : "petId 쿼리를 양의 정수 하나로 보내 주세요."));
    }
    assertThat(state(id)).isEqualTo("PENDING");
    assertThat(jobs.findById(id)).isEmpty();
  }

  HttpResponse<String> raw(String url, Cookie cookie, String header, String origin)
      throws Exception {
    var builder =
        HttpRequest.newBuilder(URI.create(url))
            .timeout(Duration.ofSeconds(15))
            .header("Content-Type", "multipart/form-data; boundary=absent")
            .POST(HttpRequest.BodyPublishers.ofString("broken multipart"));
    if (cookie != null) builder.header("Cookie", cookie.getName() + "=" + cookie.getValue());
    if (header != null) builder.header("X-Pawmento-Upload", header);
    if (origin != null) builder.header("Origin", origin);
    return HttpClient.newHttpClient()
        .send(
            builder.build(),
            HttpResponse.BodyHandlers.ofString(java.nio.charset.StandardCharsets.UTF_8));
  }

  long fileCount() throws Exception {
    try (var files = Files.list(ROOT.resolve("tmp/uploads"))) {
      return files.count();
    }
  }

  byte[] fixture(String name) throws Exception {
    try (var in = getClass().getResourceAsStream("/media/" + name)) {
      return in.readAllBytes();
    }
  }

  void drain() {
    for (int n = 0; n < 100 && worker.processNext(); n++) {}
  }

  String state(long id) {
    return assets.findById(id).orElseThrow().getStatus().name();
  }

  long received(Owner owner, String mime, byte[] data) throws Exception {
    long id = session(owner, mime, data.length);
    upload(owner, id, data).andExpect(status().isAccepted());
    return id;
  }

  @Test
  @DisplayName("#33-S1 실제 사진·음성을 검증해 READY와 안전한 메타데이터를 제공한다")
  void mediaReady() throws Exception {
    Owner imageOwner = owner();
    var uploaded = receivePngAtReturnedPath(imageOwner);
    long pngId = uploaded.id();
    var png = assertImageReady(imageOwner, pngId, uploaded.statusPath(), "image/png");
    String previewUrl = JsonPath.read(png.getResponse().getContentAsString(), "$.previewPath");
    mvc.perform(get(previewUrl).cookie(imageOwner.cookie())).andExpect(status().isOk());
    mvc.perform(
            get("/api/v1/pets/" + imageOwner.petId() + "/media/" + pngId)
                .cookie(imageOwner.cookie()))
        .andExpect(status().isNotFound());
    mvc.perform(get("/api/v1/media/" + pngId).cookie(imageOwner.cookie()))
        .andExpect(status().isBadRequest());
    for (var pair :
        List.of(
            new String[] {"sample.jpg", "image/jpeg"},
            new String[] {"sample.webp", "image/webp"})) {
      long id = received(imageOwner, pair[1], fixture(pair[0]));
      assertImageReady(imageOwner, id, path(imageOwner, id), pair[1]);
    }

    for (var pair :
        List.of(
            new String[] {"sample.webm", "audio/webm"},
            new String[] {"sample.ogg", "audio/ogg"},
            new String[] {"sample.m4a", "audio/mp4"},
            new String[] {"sample.mp3", "audio/mpeg"})) {
      long id = received(imageOwner, pair[1], fixture(pair[0]));
      drain();
      assertThat(state(id)).as("%s", pair[0]).isEqualTo("READY");
      mvc.perform(get(path(imageOwner, id)).cookie(imageOwner.cookie()))
          .andExpect(jsonPath("$.mimeType").value("audio/mp4"))
          .andExpect(jsonPath("$.durationMs").isNumber())
          .andExpect(jsonPath("$.thumbnailPath").isEmpty());
      var body =
          mvc.perform(get(path(imageOwner, id, "/preview")).cookie(imageOwner.cookie()))
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsByteArray();
      assertThat(new String(body, java.nio.charset.StandardCharsets.ISO_8859_1))
          .doesNotContain("PRIVATE_DEVICE_DATA");
    }
  }

  private MvcResult assertImageReady(Owner a, long id, String statusPath, String mime)
      throws Exception {
    drain();
    assertThat(state(id)).as("%s", mime).isEqualTo("READY");
    var response =
        mvc.perform(get(statusPath).cookie(a.cookie()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("READY"))
            .andExpect(jsonPath("$.width").value(80))
            .andExpect(jsonPath("$.height").value(40))
            .andExpect(jsonPath("$.previewPath").value(path(a, id, "/preview")))
            .andExpect(jsonPath("$.storageKey").doesNotExist())
            .andReturn();
    mvc.perform(get(path(a, id, "/thumbnail")).cookie(a.cookie()))
        .andExpect(status().isOk())
        .andExpect(content().contentType("image/jpeg"));
    assertThat(assets.findById(id).orElseThrow().isTemporaryFileDeleted()).isTrue();
    assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo("DONE");
    return response;
  }

  @Test
  @DisplayName("#33-S3 위조 MIME·손상 파일·영상 트랙·5분 초과 음성을 REJECTED로 처리한다")
  void rejectsInvalidMedia() throws Exception {
    assertDeclaredFormats();
    assertInvalidSessionRequests(owner());

    byte[] jpg = fixture("sample.jpg");
    byte[] png = fixture("sample.png");
    byte[] webp = fixture("sample.webp");
    record InvalidSample(String description, String mime, byte[] bytes) {}
    for (var sample :
        List.of(
            new InvalidSample("JPEG로 신고한 PNG", "image/jpeg", png),
            new InvalidSample("손상 PNG", "image/png", new byte[] {1, 2, 3}),
            new InvalidSample("음성으로 신고한 영상", "audio/mp4", fixture("video.mp4")),
            new InvalidSample("5분 초과 음성", "audio/ogg", fixture("too-long.ogg")),
            new InvalidSample("잘린 JPEG", "image/jpeg", Arrays.copyOf(jpg, 25)),
            new InvalidSample("픽셀 한도 초과 PNG", "image/png", fixture("too-many-pixels.png")),
            new InvalidSample("미지원 코덱", "audio/mp4", fixture("unsupported.m4a")),
            new InvalidSample(
                "이어 붙인 JPEG",
                "image/jpeg",
                java.nio.ByteBuffer.allocate(jpg.length * 2).put(jpg).put(jpg).array()),
            new InvalidSample("뒤에 1바이트가 붙은 PNG", "image/png", Arrays.copyOf(png, png.length + 1)),
            new InvalidSample(
                "뒤에 1바이트가 붙은 WebP", "image/webp", Arrays.copyOf(webp, webp.length + 1)))) {
      Owner a = owner();
      long id = received(a, sample.mime(), sample.bytes());
      drain();
      assertThat(state(id)).as("%s", sample.description()).isEqualTo("REJECTED");
      mvc.perform(get(path(a, id, "/preview")).cookie(a.cookie())).andExpect(status().isConflict());
      assertThat(assets.findById(id).orElseThrow().isTemporaryFileDeleted())
          .as("%s 임시 파일 정리", sample.description())
          .isTrue();
    }
  }

  @Test
  @DisplayName("#268-S2/S4 ffprobe를 통과한 가운데 손상 JPEG도 실제 전체 디코딩에서 거부하고 재시도하지 않는다")
  void jpegEntropyCorruptionRejected() throws Exception {
    byte[] broken = fixture("sample.jpg");
    int scan = -1;
    for (int i = 0; i < broken.length - 3; i++) {
      if ((broken[i] & 255) == 255 && (broken[i + 1] & 255) == 0xda) {
        scan = i + 2 + ((broken[i + 2] & 255) << 8 | (broken[i + 3] & 255));
        break;
      }
    }
    assertThat(scan).isPositive().isLessThan(broken.length - 2);
    // SOI/SOS 헤더와 EOI는 유지하고 압축 스캔 데이터만 손상시킨다.
    broken[scan] = (byte) 255;
    Path candidate = ROOT.resolve("corrupt-scan.jpg");
    Files.write(candidate, broken);
    var probe =
        parserProcess.run(
            List.of(
                parserProperties.ffprobe(),
                "-v",
                "error",
                "-threads",
                "1",
                "-f",
                "jpeg_pipe",
                "-i",
                candidate.toString(),
                "-count_frames",
                "-show_entries",
                "stream=codec_name,codec_type,width,height,nb_read_frames",
                "-of",
                "json"));
    var info = tools.jackson.databind.json.JsonMapper.builder().build().readTree(probe);
    assertThat(info.path("streams").size()).isEqualTo(1);
    assertThat(info.path("streams").get(0).path("nb_read_frames").asText()).isEqualTo("1");
    Owner a = owner();
    long id = received(a, "image/jpeg", broken);
    drain();
    assertThat(state(id)).isEqualTo("REJECTED");
    var asset = assets.findById(id).orElseThrow();
    assertThat(asset.getFailureReason()).isEqualTo("INVALID_MEDIA");
    assertThat(asset.getVerified()).isNull();
    assertThat(asset.isTemporaryFileDeleted()).isTrue();
    assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo("DONE");
    org.mockito.Mockito.verify(parserProcess)
        .run(
            org.mockito.ArgumentMatchers.argThat(
                args ->
                    args.contains("-xerror")
                        && args.contains("jpeg_pipe")
                        && args.contains("null")));

    assertParserExitClassifications();
  }

  private void assertParserExitClassifications() {
    var process = new BoundedMediaProcess(new MediaParserProperties("ffmpeg", "ffprobe", 1, 45, 60));
    for (int exit : new int[] {183, 187}) {
      String stderr = exit == 183 ? "Invalid data found when processing input" : "End of file";
      var command = parserExitCommand(exit, stderr);
      assertThatThrownBy(() -> process.run(command))
          .as("일반 파서 종료 %s", exit)
          .isInstanceOfSatisfying(
              MediaValidationFailedException.class,
              e -> assertThat(e.reason()).isEqualTo("INVALID_MEDIA"));
      assertThatThrownBy(() -> process.runAudioConversion(command))
          .as("음성 변환 종료 %s", exit)
          .isInstanceOfSatisfying(
              MediaValidationFailedException.class,
              e -> assertThat(e.reason()).isEqualTo("INVALID_MEDIA"));
    }
    for (int exit : new int[] {127, 137, 152}) {
      var command = parserExitCommand(exit, "end of file corrupt");
      assertThatThrownBy(() -> process.runAudioConversion(command))
          .as("음성 변환 종료 %s", exit)
          .isInstanceOfSatisfying(
              MediaProcessUnavailableException.class,
              failure -> {
                var diagnostic = failure.diagnostic();
                assertThat(diagnostic.exitCode()).isEqualTo(exit);
                assertThat(diagnostic.cpuMillis()).isNull();
                assertThat(diagnostic.stage()).isEqualTo("AUDIO_CONVERSION");
                assertThat(diagnostic.cpuLimitSeconds()).isEqualTo(45);
                assertThat(diagnostic.timeoutSeconds()).isEqualTo(60);
                assertThat(diagnostic.elapsedMillis()).isNotNegative();
                assertThat(diagnostic.reason())
                    .isEqualTo(exit == 127 ? Reason.EXECUTION_FAILURE : Reason.ABNORMAL_EXIT);
              });
    }
    var missingFile = parserExitCommand(254, "No such file or directory");
    assertThatThrownBy(() -> process.run(missingFile))
        .isInstanceOfSatisfying(
            MediaProcessUnavailableException.class,
            failure -> {
              assertThat(failure.diagnostic().reason()).isEqualTo(Reason.EXECUTION_FAILURE);
              assertThat(failure.budgetRetryCandidate()).isFalse();
            });
  }

  private List<String> parserExitCommand(int exit, String stderr) {
    return List.of(
        "/usr/bin/python3",
        "-c",
        "import sys;sys.stderr.write(sys.argv[1]);sys.exit(int(sys.argv[2]))",
        stderr,
        Integer.toString(exit));
  }

  @Test
  @DisplayName("#33-S10 EXIF 방향을 보정하고 원본 메타데이터를 서비스본에서 제거한다")
  void orientationAndPrivacy() throws Exception {
    Owner a = owner();
    long id = received(a, "image/jpeg", fixture("oriented.jpg"));
    drain();
    mvc.perform(get(path(a, id)).cookie(a.cookie()))
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.width").value(40))
        .andExpect(jsonPath("$.height").value(80));
    byte[] service =
        mvc.perform(get(path(a, id, "/preview")).cookie(a.cookie()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    assertThat(new String(service, java.nio.charset.StandardCharsets.ISO_8859_1))
        .doesNotContain("Exif", "PRIVATE_GPS_DEVICE_DATA");
  }

  @Test
  @DisplayName("#33-S8 미리보기의 인증·소유권·Range·HEAD·416을 검사한다")
  void authenticatedRange() throws Exception {
    Owner a = owner(), b = owner();
    long id = received(a, "audio/ogg", fixture("sample.ogg"));
    drain();
    String url = path(a, id, "/preview");
    mvc.perform(get(url)).andExpect(status().isUnauthorized());
    mvc.perform(get(url).cookie(b.cookie())).andExpect(status().isForbidden());
    var full =
        mvc.perform(get(url).cookie(a.cookie()))
            .andExpect(status().isOk())
            .andExpect(header().string("X-Content-Type-Options", "nosniff"))
            .andExpect(header().string("Cache-Control", "private, no-store"))
            .andReturn()
            .getResponse()
            .getContentAsByteArray();
    mvc.perform(get(url).cookie(a.cookie()).header("Range", "bytes=0-9"))
        .andExpect(status().isPartialContent())
        .andExpect(header().string("Content-Range", "bytes 0-9/" + full.length))
        .andExpect(content().bytes(Arrays.copyOf(full, 10)));
    mvc.perform(get(url).cookie(a.cookie()).header("Range", "bytes=-10"))
        .andExpect(status().isPartialContent())
        .andExpect(content().bytes(Arrays.copyOfRange(full, full.length - 10, full.length)));
    mvc.perform(head(url).cookie(a.cookie()))
        .andExpect(status().isOk())
        .andExpect(content().bytes(new byte[0]))
        .andExpect(header().string("Content-Length", Integer.toString(full.length)));
    mvc.perform(get(url).cookie(a.cookie()).header("Range", "bytes=" + full.length + "-"))
        .andExpect(status().isRequestedRangeNotSatisfiable());
    mvc.perform(get(path(a, id, "/thumbnail")).cookie(a.cookie())).andExpect(status().isNotFound());
    var client = HttpClient.newHttpClient();
    String cookie = a.cookie().getName() + "=" + a.cookie().getValue();
    var actual =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + url))
                .header("Cookie", cookie)
                .header("Range", "bytes=0-9")
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertThat(actual.statusCode()).isEqualTo(206);
    assertThat(actual.body()).isEqualTo(Arrays.copyOf(full, 10));
    var actualHead =
        client.send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + url))
                .header("Cookie", cookie)
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .build(),
            HttpResponse.BodyHandlers.ofByteArray());
    assertThat(actualHead.statusCode()).isEqualTo(200);
    assertThat(actualHead.body()).isEmpty();
  }

  @Test
  @DisplayName("#33-S7 취소·만료 세션·미사용 READY와 실패 파일을 정리하고 중복 삭제는 허용한다")
  void cancellationAndExpiry() throws Exception {
    Owner a = owner();
    long ready = received(a, "image/png", fixture("sample.png"));
    drain();
    long pending = session(a, "image/png", 3);
    mvc.perform(delete(path(a, ready)).cookie(a.cookie())).andExpect(status().isAccepted());
    drain();
    assertThat(state(ready)).isEqualTo("DELETED");
    mvc.perform(delete(path(a, ready)).cookie(a.cookie())).andExpect(status().isAccepted());
    jdbc.update(
        "update media_assets set created_at=created_at-interval '20 minutes',expires_at=? where"
            + " id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        pending);
    long expiredReady = received(a, "image/png", fixture("sample.png"));
    drain();
    jdbc.update(
        "update media_assets set created_at=created_at-interval '3"
            + " seconds',ready_at=ready_at-interval '2 seconds',unattached_expires_at=? where id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        expiredReady);
    long failed = received(a, "image/png", new byte[] {1, 2, 3});
    drain();
    cleanupUseCase.cleanup();
    drain();
    for (long id : List.of(pending, expiredReady, failed))
      assertThat(state(id)).isEqualTo("DELETED");
    for (long id : List.of(ready, expiredReady)) {
      var verified = assets.findById(id).orElseThrow().getVerified();
      assertThat(ROOT.resolve("files").resolve(verified.storageKey() + ".media")).doesNotExist();
      assertThat(ROOT.resolve("files").resolve(verified.storageKey() + ".thumb")).doesNotExist();
    }
  }

  @Test
  @DisplayName("#33-S4 작업 임대 만료 후 재처리하며 이전 임대의 완료는 READY를 덮어쓰지 못한다")
  void leaseRecovery() throws Exception {
    Owner a = owner();
    long id = received(a, "image/png", fixture("sample.png"));
    var old = workTransactions.claim().orElseThrow();
    assertThat(old.assetId()).isEqualTo(id);
    assertThat(workTransactions.claim()).isEmpty();
    jdbc.update(
        "update media_validation_jobs set lease_until=? where asset_id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        id);
    drain();
    assertThat(state(id)).isEqualTo("READY");
    workTransactions.rejected(old, "STALE_FAILURE");
    assertThat(state(id)).isEqualTo("READY");
    assertThat(jobs.findById(id).orElseThrow().getAttempts()).isEqualTo(2);
  }

  @Test
  @DisplayName("#33-S7 검증 중 취소하면 늦게 온 검증 결과는 파일을 되살리지 않는다")
  void cancelValidation() throws Exception {
    Owner a = owner();
    long id = received(a, "image/png", fixture("sample.png"));
    var work = workTransactions.claim().orElseThrow();
    mvc.perform(delete(path(a, id)).cookie(a.cookie())).andExpect(status().isAccepted());
    var fake =
        new com.pawmento.media.domain.VerifiedMedia(
            UUID.randomUUID().toString(), "image/png", 10, "a".repeat(64), null, 1, 1, null);
    workTransactions.success(work, fake, Optional.empty());
    drain();
    assertThat(state(id)).isEqualTo("DELETED");
  }

  @Test
  @DisplayName("#33-S16 오래된 미추적 파일만 제거하며 READY 파일과 현재 작업 파일을 보존한다")
  void orphanCollection() throws Exception {
    Owner a = owner();
    long id = received(a, "image/png", fixture("sample.png"));
    drain();
    Path kept =
        ROOT.resolve("files")
            .resolve(assets.findById(id).orElseThrow().getVerified().storageKey() + ".media");
    var old = java.nio.file.attribute.FileTime.from(Instant.now().minusSeconds(172800));
    Files.setLastModifiedTime(kept, old);
    Path orphan = ROOT.resolve("files").resolve(UUID.randomUUID() + ".media");
    Files.writeString(orphan, "orphan");
    Files.setLastModifiedTime(orphan, old);
    long processing = received(a, "image/png", fixture("sample.png"));
    var lease = workTransactions.claim().orElseThrow();
    Path active = ROOT.resolve("files").resolve(lease.token() + ".media");
    Files.writeString(active, "working");
    Files.setLastModifiedTime(active, old);

    Path workspace = ROOT.resolve("tmp/work/decode-abandoned");
    Files.createDirectory(workspace);
    Path outside = ROOT.resolve("keep-" + UUID.randomUUID());
    Files.writeString(outside, "keep");
    Files.createSymbolicLink(workspace.resolve("link"), outside);
    Files.writeString(workspace.resolve("input"), "abandoned");
    Path multipart = ROOT.resolve("tmp/multipart/old.tmp");
    Files.writeString(multipart, "stale");
    Files.setLastModifiedTime(workspace, old);
    Files.setLastModifiedTime(multipart, old);
    orphans.collect(Instant.now().minusSeconds(86400));
    assertThat(orphan).doesNotExist();
    assertThat(kept).exists();
    assertThat(active).exists();

    assertThat(workspace).doesNotExist();
    assertThat(multipart).doesNotExist();
    assertThat(Files.readString(outside)).isEqualTo("keep");
  }

  @Test
  @DisplayName("#33-S9 삭제 실패를 DB 작업으로 남기고 재시도하여 만료된 파일을 정리한다")
  void durableDeletionRetry() throws Exception {
    Owner a = owner();
    long id = session(a, "image/png", 3);
    var asset = assets.findById(id).orElseThrow();
    Path blocked = ROOT.resolve("tmp/uploads").resolve(asset.getTemporaryStorageKey() + ".upload");
    Files.createDirectory(blocked);
    mvc.perform(delete(path(a, id)).cookie(a.cookie())).andExpect(status().isAccepted());
    drain();
    assertThat(state(id)).isEqualTo("DELETING");
    assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo("RETRY");
    assertThat(jobs.findById(id).orElseThrow().getLastError()).isNotBlank();
    Files.delete(blocked);
    jdbc.update(
        "update media_validation_jobs set next_attempt_at=? where asset_id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        id);
    drain();
    assertThat(state(id)).isEqualTo("DELETED");
  }

  @Test
  @DisplayName("#33-S9 참조 수가 남아 있는 파일은 취소·만료 정리에서 보존한다")
  void referencedFilePreserved() throws Exception {
    Owner a = owner();
    long id = received(a, "image/png", fixture("sample.png"));
    drain();
    jdbc.update(
        "update media_assets set created_at=created_at-interval '3"
            + " seconds',ready_at=ready_at-interval '2"
            + " seconds',reference_count=1,unattached_expires_at=? where id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        id);
    mvc.perform(delete(path(a, id)).cookie(a.cookie())).andExpect(status().isConflict());
    cleanupUseCase.cleanup();
    drain();
    assertThat(state(id)).isEqualTo("READY");
    var a1 = assets.findById(id).orElseThrow();
    assertThat(ROOT.resolve("files").resolve(a1.getVerified().storageKey() + ".media")).exists();
  }

  @Test
  @DisplayName("#33-S8 다중 Range의 실제 HTTP 본문 길이는 선언 길이와 일치하고 연결이 끝난다")
  void multipleRanges() throws Exception {
    Owner a = owner();
    long id = received(a, "audio/ogg", fixture("sample.ogg"));
    drain();
    var client = HttpClient.newHttpClient();
    var request =
        HttpRequest.newBuilder(URI.create("http://localhost:" + port + path(a, id, "/preview")))
            .timeout(Duration.ofSeconds(10))
            .header("Cookie", a.cookie().getName() + "=" + a.cookie().getValue())
            .header("Range", "bytes=0-9,20-29")
            .GET()
            .build();
    var response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    assertThat(response.statusCode()).isEqualTo(206);
    assertThat(response.headers().firstValue("Content-Type").orElseThrow())
        .startsWith("multipart/byteranges");
    response
        .headers()
        .firstValue("Content-Length")
        .ifPresent(value -> assertThat(Long.parseLong(value)).isEqualTo(response.body().length));
    String body = new String(response.body(), java.nio.charset.StandardCharsets.ISO_8859_1);
    assertThat(body).contains("Content-Range: bytes 0-9/", "Content-Range: bytes 20-29/");
  }

  @Test
  @DisplayName("#33-S16 [장애] 실제 FFmpeg 쓰기 실패 후 원본을 보존하고 재시도하면 READY로 복구한다")
  void realParserOutputFailureRecovery() throws Exception {
    var failFirst = new java.util.concurrent.atomic.AtomicBoolean(true);
    org.mockito.Mockito.doAnswer(
            invocation -> {
              @SuppressWarnings("unchecked")
              var args = (List<String>) invocation.getArgument(0);
              if (args.getLast().endsWith("service.png") && failFirst.getAndSet(false)) {
                var changed = new ArrayList<>(args);
                changed.set(changed.size() - 1, "/dev/full");
                return parserProcess.run(changed);
              }
              return invocation.callRealMethod();
            })
        .when(parserProcess)
        .run(org.mockito.ArgumentMatchers.anyList());
    Owner a = owner();
    byte[] bytes = fixture("sample.png");
    long id = received(a, "image/png", bytes);
    var asset = assets.findById(id).orElseThrow();
    drain();
    assertThat(state(id)).isEqualTo("PROCESSING");
    assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo("RETRY");
    Path original = ROOT.resolve("tmp/uploads").resolve(asset.getTemporaryStorageKey() + ".upload");
    assertThat(Files.readAllBytes(original)).isEqualTo(bytes);
    jdbc.update(
        "update media_validation_jobs set next_attempt_at=? where asset_id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        id);
    drain();
    assertThat(state(id)).isEqualTo("READY");
    assertThat(original).doesNotExist();
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  @DisplayName("#33-S3 #268-S1 5분 모노·스테레오 원본은 실제 길이를 검사해 모노 AAC 서비스본으로 검증한다")
  void audioDurationBoundary(boolean stereo) throws Exception {
    Owner a = owner();
    byte[] input =
        stereo ? generatedAudio("stereo-five-minutes", 2, 300) : fixture("five-minutes.ogg");
    long id = received(a, "audio/ogg", input);
    drain();
    assertThat(state(id))
        .as("검증 실패 사유: %s", assets.findById(id).orElseThrow().getFailureReason())
        .isEqualTo("READY");
    var verified = assets.findById(id).orElseThrow().getVerified();
    assertThat(verified.durationMs()).isLessThanOrEqualTo(300000L);
    Path service = ROOT.resolve("files").resolve(verified.storageKey() + ".media");
    var info = audioInfo(service);
    assertThat(info.path("streams").get(0).path("codec_name").asText()).isEqualTo("aac");
    assertThat(info.path("streams").get(0).path("channels").asInt()).isEqualTo(1);
    assertThat(info.path("streams").get(0).path("sample_rate").asText()).isEqualTo("48000");
  }

  @Test
  @DisplayName("#268-S2 5분을 넘는 실제 음성은 변환 예산이 늘어나도 검증 거부한다")
  void excessiveDuration() throws Exception {
    Owner a = owner();
    long id = received(a, "audio/ogg", generatedAudio("too-long", 1, 301));
    drain();
    assertThat(state(id)).isEqualTo("REJECTED");
    assertThat(assets.findById(id).orElseThrow().getFailureReason()).isEqualTo("AUDIO_TOO_LONG");
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(ints = {137, 152})
  @DisplayName("#268-S4/S5 강제 종료와 형식 오류 stderr가 함께 와도 원본을 보존하고 재시도 후 READY다")
  void signalledConversionRetried(int exit) throws Exception {
    var first = new java.util.concurrent.atomic.AtomicBoolean(true);
    org.mockito.Mockito.doAnswer(
            inv -> {
              if (first.compareAndSet(true, false))
                return new com.pawmento.media.adapter.out.storage.BoundedMediaProcess(
                        parserProperties)
                    .runAudioConversion(
                        List.of(
                            "/usr/bin/python3",
                            "-c",
                            "import sys;sys.stderr.write('corrupt end of file');sys.exit("
                                + exit
                                + ")"));
              return inv.callRealMethod();
            })
        .when(parserProcess)
        .runAudioConversion(org.mockito.ArgumentMatchers.anyList());
    Owner a = owner();
    byte[] input = fixture("sample.ogg");
    long id = received(a, "audio/ogg", input);
    var original =
        ROOT.resolve("tmp/uploads")
            .resolve(assets.findById(id).orElseThrow().getTemporaryStorageKey() + ".upload");
    drain();
    assertThat(state(id)).isEqualTo("PROCESSING");
    assertThat(jobs.findById(id).orElseThrow().getStatus()).isEqualTo("RETRY");
    assertThat(Files.readAllBytes(original)).isEqualTo(input);
    jdbc.update(
        "update media_validation_jobs set next_attempt_at=? where asset_id=?",
        java.sql.Timestamp.from(Instant.now().minusSeconds(1)),
        id);
    drain();
    assertThat(state(id)).isEqualTo("READY");
    assertThat(original).doesNotExist();
  }

  private byte[] generatedAudio(String name, int channels, int seconds) throws Exception {
    Path directory = ROOT.resolve("test-fixtures");
    Files.createDirectories(directory);
    Path input = directory.resolve("source.ogg");
    if (!Files.exists(input)) Files.write(input, fixture("five-minutes.ogg"));
    Path output = directory.resolve(name + ".ogg");
    if (!Files.exists(output)) {
      Path log = directory.resolve(name + ".log");
      var command =
          new ArrayList<>(
              List.of(
                  parserProperties.ffmpeg(),
                  "-nostdin",
                  "-v",
                  "error",
                  "-y",
                  "-i",
                  input.toString(),
                  "-map_metadata",
                  "-1"));
      // 정상 5분 입력에는 무음을 추가하지 않고, 길이 초과 픽스처만 연장한다.
      if (seconds > 300) command.addAll(List.of("-af", "apad"));
      command.addAll(
          List.of(
              "-t",
              Integer.toString(seconds),
              "-ac",
              Integer.toString(channels),
              "-ar",
              "48000",
              "-c:a",
              "libopus",
              "-b:a",
              "96k",
              "-threads",
              "1",
              output.toString()));
      var process =
          new ProcessBuilder(command)
              .redirectOutput(ProcessBuilder.Redirect.DISCARD)
              .redirectError(log.toFile())
              .start();
      try {
        assertThat(process.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(process.exitValue()).as("픽스처 생성: %s", Files.readString(log)).isZero();
      } finally {
        if (process.isAlive()) process.destroyForcibly();
      }
    }
    assertThat(Files.size(output)).isLessThanOrEqualTo(15L * 1024 * 1024);
    var stream = audioInfo(output).path("streams").get(0);
    assertThat(stream.path("channels").asInt()).isEqualTo(channels);
    assertThat(stream.path("codec_name").asText()).isEqualTo("opus");
    return Files.readAllBytes(output);
  }

  private tools.jackson.databind.JsonNode audioInfo(Path file) {
    String result =
        parserProcess.run(
            List.of(
                parserProperties.ffprobe(),
                "-v",
                "error",
                "-show_streams",
                "-of",
                "json",
                file.toString()));
    return tools.jackson.databind.json.JsonMapper.builder().build().readTree(result);
  }

  private record UploadedSession(long id, String statusPath) {}

  private UploadedSession receivePngAtReturnedPath(Owner a) throws Exception {
    byte[] data = fixture("sample.png");
    var created = create(a, "image/png", data.length).andExpect(status().isCreated()).andReturn();
    long id = number(created, "$.assetId");
    assertThat(JsonPath.<String>read(created.getResponse().getContentAsString(), "$.status"))
        .isEqualTo("PENDING");
    String statusUrl = JsonPath.read(created.getResponse().getContentAsString(), "$.statusPath");
    String contentUrl = JsonPath.read(created.getResponse().getContentAsString(), "$.contentPath");
    assertThat(statusUrl).isEqualTo("/api/v1/media/" + id + "?petId=" + a.petId());
    assertThat(contentUrl).isEqualTo(path(a, id, "/content"));
    mvc.perform(
            multipart(contentUrl)
                .file(new MockMultipartFile("file", "a.png", "image/png", data))
                .param("petId", Long.toString(a.petId() + 1))
                .cookie(a.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            multipart(contentUrl)
                .file(new MockMultipartFile("file", "a.png", "image/png", data))
                .param("note", "extra form field")
                .cookie(a.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isBadRequest());
    String boundary = "media-domain-root";
    var body = new java.io.ByteArrayOutputStream();
    body.write(
        ("--"
                + boundary
                + "\r\n"
                + "Content-Disposition: form-data; name=\"file\"; filename=\"a.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n")
            .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    body.write(data);
    body.write(("\r\n--" + boundary + "--\r\n").getBytes(java.nio.charset.StandardCharsets.UTF_8));
    var uploaded =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + contentUrl))
                    .timeout(Duration.ofSeconds(10))
                    .header("Cookie", a.cookie().getName() + "=" + a.cookie().getValue())
                    .header("Origin", "http://localhost:" + port)
                    .header("X-Pawmento-Upload", "1")
                    .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                    .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(uploaded.statusCode()).isEqualTo(202);
    return new UploadedSession(id, statusUrl);
  }

  @Test
  @DisplayName("#79-S1 petId 헤더·본문은 필수 쿼리를 대체하지 못하고 모든 미디어 API가 공통 400을 반환한다")
  void petHeaderCannotSupplyQuery() throws Exception {
    Owner a = owner();
    long id = session(a, "image/png", 3);
    String base = "/api/v1/media/" + id;
    for (String query :
        new String[] {
          "", "?petId=", "?petId=0", "?petId=abc", "?petId=1&petId=2", "?petId=1&%70etId=2"
        }) {
      var requests =
          List.of(
              post(URI.create("/api/v1/media/uploads" + query))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(body("image/png", 3).replace("}", ",\"petId\":" + a.petId() + "}")),
              get(URI.create(base + query)),
              get(URI.create(base + "/preview" + query)),
              get(URI.create(base + "/thumbnail" + query)),
              delete(URI.create(base + query)),
              multipart(URI.create(base + "/content" + query))
                  .file(new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3}))
                  .param("petId", a.petId().toString())
                  .header("Origin", "http://localhost")
                  .header("X-Pawmento-Upload", "1"));
      for (var request : requests)
        mvc.perform(request.cookie(a.cookie()).header("petId", a.petId().toString()))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION"))
            .andExpect(jsonPath("$.message").isNotEmpty());
      for (String suffix : new String[] {"/preview", "/thumbnail"})
        mvc.perform(
                head(URI.create(base + suffix + query))
                    .cookie(a.cookie())
                    .header("petId", a.petId()))
            .andExpect(status().isBadRequest());
    }
    assertThat(state(id)).isEqualTo("PENDING");
    assertThat(jobs.findById(id)).isEmpty();
  }

  @Test
  @DisplayName("#79-S2 유효한 petId 쿼리는 상충하는 헤더보다 우선하고 기존 업로드·열람·삭제가 동작한다")
  void petQueryIgnoresConflictingHeader() throws Exception {
    Owner a = owner(), other = owner();
    byte[] data = fixture("sample.png");
    var result =
        mvc.perform(
                post("/api/v1/media/uploads?petId=" + a.petId())
                    .cookie(a.cookie())
                    .header("petId", other.petId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body("image/png", data.length)))
            .andExpect(status().isCreated())
            .andReturn();
    long id = number(result, "$.assetId");
    mvc.perform(
            multipart(path(a, id, "/content"))
                .file(new MockMultipartFile("file", "a.png", "image/png", data))
                .cookie(a.cookie())
                .header("petId", other.petId())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isAccepted());
    drain();
    mvc.perform(get(path(a, id)).cookie(a.cookie()).header("petId", other.petId()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"));
    for (String suffix : new String[] {"/preview", "/thumbnail"}) {
      mvc.perform(get(path(a, id, suffix)).cookie(a.cookie()).header("petId", other.petId()))
          .andExpect(status().isOk());
      mvc.perform(head(path(a, id, suffix)).cookie(a.cookie()).header("petId", other.petId()))
          .andExpect(status().isOk());
    }
    mvc.perform(delete(path(a, id)).cookie(a.cookie()).header("petId", other.petId()))
        .andExpect(status().isAccepted());
  }

  @Test
  @DisplayName(
      "#361-S8 커뮤니티 이미지는 petId 없이 올리고 업로더가 조회·삭제한다 (고침 #605: 응답 경로에서 petId=null 제거)")
  void communityImageWithoutPet() throws Exception {
    Owner a = owner();
    byte[] data = fixture("sample.png");
    long id = communitySession(a, "image/png", data.length);
    assertThat(jdbc.queryForObject("select pet_id from media_assets where id=?", Long.class, id))
        .isNull();
    uploadUnscopedImage(a, id, data);
    drain();
    String path = "/api/v1/media/" + id;
    mvc.perform(get(path).cookie(a.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"))
        .andExpect(jsonPath("$.contentPath").value(path + "/content"))
        .andExpect(jsonPath("$.statusPath").value(path))
        .andExpect(jsonPath("$.previewPath").value(path + "/preview"))
        .andExpect(jsonPath("$.thumbnailPath").value(path + "/thumbnail"));
    for (String suffix : new String[] {"/preview", "/thumbnail"})
      mvc.perform(get(path + suffix).cookie(a.cookie())).andExpect(status().isOk());
    mvc.perform(delete(path).cookie(a.cookie())).andExpect(status().isAccepted());
  }

  @Test
  @DisplayName("#627-S2 등록 전 프로필 사진은 반려동물 없이 올리고 업로더만 조회하거나 취소할 수 있다")
  void profileImageBeforePetRegistration() throws Exception {
    Owner uploader = owner(), other = owner();
    byte[] image = fixture("sample.png");
    for (String field : List.of("", ",\"profilePhotoAssetId\":null",
        ",\"profilePhotoAssetId\":0", ",\"profilePhotoAssetId\":-1")) {
      String request = "{\"name\":\"등록할 아이\",\"species\":\"DOG\"" + field + "}";
      var response = mvc.perform(post("/api/v1/pets")
              .cookie(uploader.cookie()).contentType(MediaType.APPLICATION_JSON).content(request))
          .andReturn().getResponse();
      assertThat(response.getStatus()).as("request=%s", request).isEqualTo(400);
      assertThat(JsonPath.<String>read(response.getContentAsString(), "$.code"))
          .as("request=%s", request).isEqualTo("VALIDATION");
    }
    long id = registrationPhotoSession(uploader, image.length);
    String path = "/api/v1/media/" + id;
    assertThat(jdbc.queryForObject("select pet_id from media_assets where id=?", Long.class, id))
        .isNull();
    mvc.perform(registrationRequest(uploader, id, "등록할 아이"))
        .andExpect(status().isConflict());

    mvc.perform(multipart(path + "/content")
            .file(new MockMultipartFile("file", "profile.png", "image/png", image))
            .cookie(other.cookie())
            .header("Origin", "http://localhost")
            .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isForbidden());
    uploadUnscopedImage(uploader, id, image);
    drain();

    mvc.perform(registrationRequest(other, id, "다른 회원"))
        .andExpect(status().isNotFound());
    assertThat(petCount(uploader)).isOne();
    assertThat(petCount(other)).isOne();
    var unlinked = assets.findById(id).orElseThrow();
    assertThat(unlinked.getPetId()).isNull();
    assertThat(unlinked.getReferenceCount()).isZero();
    mvc.perform(get(path).cookie(uploader.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("READY"));
    for (String suffix : List.of("", "/preview", "/thumbnail")) {
      var denied = mvc.perform(get(path + suffix).cookie(other.cookie())).andReturn();
      var allowed = mvc.perform(get(path + suffix).cookie(uploader.cookie())).andReturn();
      assertThat(denied.getResponse().getStatus()).as("suffix=%s other", suffix).isEqualTo(403);
      assertThat(allowed.getResponse().getStatus()).as("suffix=%s uploader", suffix).isEqualTo(200);
    }
    mvc.perform(delete(path).cookie(other.cookie())).andExpect(status().isForbidden());
    mvc.perform(delete(path).cookie(uploader.cookie())).andExpect(status().isAccepted());
  }

  @Test
  @DisplayName("#627-S1 검증된 사진으로 등록하면 목록·상세와 연결된 파일에서 같은 사진을 조회한다")
  void registersWithVerifiedPhotoAndReadsIt() throws Exception {
    Owner uploader = owner();
    byte[] image = fixture("sample.png");
    long assetId = registrationPhotoSession(uploader, image.length);
    uploadUnscopedImage(uploader, assetId, image);
    drain();

    var result = mvc.perform(registrationRequest(uploader, assetId, "등록할 아이"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.profilePhoto.assetId").value(assetId))
        .andReturn();
    long petId = number(result, "$.petId");
    mvc.perform(get("/api/v1/pets/" + petId).cookie(uploader.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.profilePhoto.assetId").value(assetId));
    mvc.perform(get("/api/v1/pets").cookie(uploader.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.petId == %s)].profilePhoto.assetId", petId).value(hasItem(Math.toIntExact(assetId))));
    mvc.perform(get("/api/v1/pets/accessible").cookie(uploader.cookie()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.petId == %s)].profilePhoto.assetId", petId).value(hasItem(Math.toIntExact(assetId))));
    String photo = "/api/v1/pets/" + petId + "/profile-photo/" + assetId;
    mvc.perform(get(photo + "/content").cookie(uploader.cookie())).andExpect(status().isOk());
    mvc.perform(get(photo + "/thumbnail").cookie(uploader.cookie())).andExpect(status().isOk());
    var asset = assets.findById(assetId).orElseThrow();
    assertThat(asset.getPetId()).isEqualTo(petId);
    assertThat(asset.getReferenceCount()).isOne();
  }

  @Test
  @DisplayName("#627-S3 같은 사진으로 재시도하면 같은 프로필을 돌려주고 승계·삭제 뒤에는 409로 거절한다")
  void retryUsesOriginalPetUntilTransferredOrDeleted() throws Exception {
    Owner uploader = owner(), heir = owner();
    long assetId = registrationPhotos.ready(uploader.memberId());
    long petId = number(mvc.perform(registrationRequest(uploader, assetId, "등록할 아이"))
        .andExpect(status().isCreated()).andReturn(), "$.petId");

    mvc.perform(registrationRequest(uploader, assetId, "응답 유실 재시도"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.petId").value(petId))
        .andExpect(jsonPath("$.name").value("등록할 아이"));
    assertThat(petCount(uploader)).isEqualTo(2);
    assertThat(assets.findById(assetId).orElseThrow().getReferenceCount()).isOne();

    family.save(PetFamilyMember.join(petId, heir.memberId(), Instant.now()));
    mvc.perform(delete("/api/v1/pets/" + petId).cookie(uploader.cookie()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/pets/" + petId).cookie(heir.cookie()))
        .andExpect(status().isOk()).andExpect(jsonPath("$.profilePhoto.assetId").value(assetId));
    mvc.perform(registrationRequest(uploader, assetId, "승계 뒤 재시도"))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    assertThat(petCount(uploader)).isOne();
    assertThat(petCount(heir)).isEqualTo(2);
    assertThat(assets.findById(assetId).orElseThrow().getReferenceCount()).isOne();

    mvc.perform(delete("/api/v1/pets/" + petId).cookie(heir.cookie()))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/pets/" + petId).cookie(heir.cookie()))
        .andExpect(status().isNotFound());
    mvc.perform(registrationRequest(uploader, assetId, "삭제 뒤 재시도"))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    assertThat(petCount(uploader)).isOne();
    assertThat(petCount(heir)).isOne();
    assertThat(assets.findById(assetId).orElseThrow().getReferenceCount()).isZero();
  }

  private long petCount(Owner owner) {
    return jdbc.queryForObject("select count(*) from pets where owner_member_id = ?", Long.class, owner.memberId());
  }

  @Test
  @DisplayName("#627-S3 [동시성] 두 등록 요청이 같은 사진 자산을 쓰면 한 건만 생성된다")
  void concurrentRegistrationWithSamePhotoCreatesOnePet() throws Exception {
    Owner uploader = owner();
    byte[] image = fixture("sample.png");
    long assetId = registrationPhotoSession(uploader, image.length);
    uploadUnscopedImage(uploader, assetId, image);
    drain();

    try (var executor = Executors.newFixedThreadPool(2)) {
      var start = new CountDownLatch(1);
      Callable<MvcResult> register = () -> {
        start.await();
        return mvc.perform(registrationRequest(uploader, assetId, "함께 온 아이")).andReturn();
      };
      var first = executor.submit(register);
      var second = executor.submit(register);
      start.countDown();

      var a = first.get(10, TimeUnit.SECONDS);
      var b = second.get(10, TimeUnit.SECONDS);
      assertThat(List.of(a.getResponse().getStatus(), b.getResponse().getStatus()))
          .containsExactlyInAnyOrder(201, 200);
      assertThat(number(a, "$.petId")).isEqualTo(number(b, "$.petId"));
      assertThat(assets.findById(assetId).orElseThrow().getReferenceCount()).isOne();
    }
  }

  private long registrationPhotoSession(Owner owner, int bytes) throws Exception {
    return number(
        mvc.perform(post("/api/v1/media/uploads")
                .cookie(owner.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("image/png", bytes).replace("DIARY_ATTACHMENT", "PET_PROFILE")))
            .andExpect(status().isCreated())
            .andReturn(),
        "$.assetId");
  }

  private MockHttpServletRequestBuilder registrationRequest(Owner owner, long assetId, String name) {
    return post("/api/v1/pets").cookie(owner.cookie()).contentType(MediaType.APPLICATION_JSON)
        .content("""
            {"name":"%s","species":"DOG","profilePhotoAssetId":%d}
            """.formatted(name, assetId));
  }

  @Test
  @DisplayName("#498-S5 업로더에게는 신고로 파일을 보존한 자산도 지운 자산과 같은 응답을 돌려준다")
  void retainedFilesAreNotExposedToUploader() throws Exception {
    Owner uploader = owner();
    Owner reporter = owner();
    byte[] data = fixture("sample.png");
    long retained = communitySession(uploader, "image/png", data.length);
    long removed = communitySession(uploader, "image/png", data.length);
    uploadUnscopedImage(uploader, retained, data);
    uploadUnscopedImage(uploader, removed, data);
    drain();

    var createdPost = mvc.perform(
            post("/api/v1/posts").cookie(uploader.cookie()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"category":"LIFE","title":"산책 후기","body":"본문","attachmentIds":[%d]}
                    """.formatted(retained)))
        .andExpect(status().isCreated()).andReturn();
    long postId = number(createdPost, "$.postId");
    mvc.perform(
            post("/api/v1/reports").cookie(reporter.cookie()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetType":"POST","targetId":%d,"reasonType":"HARMFUL"}
                    """.formatted(postId)))
        .andExpect(status().isCreated());
    mvc.perform(delete("/api/v1/posts/" + postId).cookie(uploader.cookie()))
        .andExpect(status().isNoContent());
    mvc.perform(delete("/api/v1/media/" + removed).cookie(uploader.cookie()))
        .andExpect(status().isAccepted());
    drain();
    assertThat(assets.findById(retained).orElseThrow().getFilesRetainedAt()).isNotNull();
    assertThat(assets.findById(removed).orElseThrow().getFilesRetainedAt()).isNull();

    for (long assetId : List.of(retained, removed)) {
      String path = "/api/v1/media/" + assetId;
      mvc.perform(get(path).cookie(uploader.cookie()))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.status").value("DELETED"))
          .andExpect(jsonPath("$.filesRetainedAt").doesNotHaveJsonPath());
      for (String suffix : List.of("/preview", "/thumbnail")) {
        mvc.perform(get(path + suffix).cookie(uploader.cookie()))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("CONFLICT"));
      }
      mvc.perform(delete(path).cookie(uploader.cookie()))
          .andExpect(status().isAccepted())
          .andExpect(content().string(""));
    }
  }

  private void uploadUnscopedImage(Owner owner, long id, byte[] data) throws Exception {
    mvc.perform(
            multipart("/api/v1/media/" + id + "/content")
                .file(new MockMultipartFile("file", "post.png", "image/png", data))
                .cookie(owner.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isAccepted());
  }

  @Test
  @DisplayName(
      "#361-S9 커뮤니티 용도에 petId를 붙이거나 음성을 올리거나 답변 용도에서 petId를 빼면 거절하고, 다른 회원·petId를 붙인 요청은 커뮤니티 자산을 쓰지 못한다")
  void communityImageRejections() throws Exception {
    Owner a = owner(), b = owner();
    mvc.perform(
            post("/api/v1/media/uploads?petId=" + a.petId())
                .cookie(a.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(communityBody("image/png", 3)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"));
    mvc.perform(
            post("/api/v1/media/uploads")
                .cookie(a.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(communityBody("audio/webm", 3)))
        .andExpect(status().isUnsupportedMediaType());
    mvc.perform(
            post("/api/v1/media/uploads")
                .cookie(a.cookie())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body("image/png", 3).replace("DIARY_ATTACHMENT", "QUESTION_ANSWER_ATTACHMENT")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"));

    long id = communitySession(a, "image/png", 3);
    String base = "/api/v1/media/" + id;
    // 주소에 petId가 없으면 본문 글자 칸의 petId도 받지 않는다. 업로더라 필터를 지나 컨트롤러에서 거절된다 (#79)
    mvc.perform(
            multipart(base + "/content")
                .file(new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3}))
                .param("petId", a.petId().toString())
                .cookie(a.cookie())
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION"));
    var requests =
        List.of(
            get(base),
            get(base + "/preview"),
            delete(base),
            multipart(base + "/content")
                .file(new MockMultipartFile("file", "a.png", "image/png", new byte[] {1, 2, 3}))
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"));
    for (var request : requests)
      mvc.perform(request.cookie(b.cookie())).andExpect(status().isForbidden());
    // 업로더라도 반려동물을 붙여 물으면 다른 반려동물의 파일로 본다
    mvc.perform(get(base + "?petId=" + a.petId()).cookie(a.cookie()))
        .andExpect(status().isForbidden());
    assertThat(state(id)).isEqualTo("PENDING");
  }

  String communityBody(String mime, long size) {
    return "{\"purpose\":\"COMMUNITY_POST_ATTACHMENT\",\"filename\":\"post.png\",\"mimeType\":\""
        + mime
        + "\",\"sizeBytes\":"
        + size
        + "}";
  }

  long communitySession(Owner a, String mime, long size) throws Exception {
    return number(
        mvc.perform(
                post("/api/v1/media/uploads")
                    .cookie(a.cookie())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(communityBody(mime, size)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andReturn(),
        "$.assetId");
  }

  String path(Owner a, long id) {
    return path(a, id, "");
  }

  String path(Owner a, long id, String suffix) {
    return "/api/v1/media/" + id + suffix + "?petId=" + a.petId();
  }

  ResultActions upload(Owner a, long id, byte[] data) throws Exception {
    return mvc.perform(
        multipart(path(a, id, "/content"))
            .file(new MockMultipartFile("file", "upload.bin", "application/octet-stream", data))
            .cookie(a.cookie())
            .header("Origin", "http://localhost")
            .header("X-Pawmento-Upload", "1"));
  }

  String body(String mime, long size) {
    return "{\"purpose\":\"DIARY_ATTACHMENT\",\"filename\":\"photo.png\",\"mimeType\":\""
        + mime
        + "\",\"sizeBytes\":"
        + size
        + "}";
  }

  ResultActions create(Owner a, String mime, long size) throws Exception {
    return mvc.perform(
        post("/api/v1/media/uploads?petId=" + a.petId())
            .cookie(a.cookie())
            .contentType(MediaType.APPLICATION_JSON)
            .content(body(mime, size)));
  }

  long session(Owner a, String mime, long size) throws Exception {
    return number(
        create(a, mime, size)
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.status").value("PENDING"))
            .andReturn(),
        "$.assetId");
  }

  Owner owner() throws Exception {
    String email = "media-" + UUID.randomUUID() + "@example.com";
    String credentials = "{\"email\":\"" + email + "\",\"password\":\"correct-password\"}";
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    credentials.substring(0, credentials.length() - 1)
                        + ",\"nickname\":\"보호자\",\"verificationToken\":\""
                        + signUpTokens.issue(email)
                        + "\"}"))
        .andExpect(status().isCreated());
    var login =
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials))
            .andExpect(status().isOk())
            .andReturn();
    Cookie cookie = login.getResponse().getCookie(AccessTokenCookie.NAME);
    long memberId = number(login, "$.id");
    long petId = registrationPhotos.createReadyPet(memberId, "보리", "DOG", null).petId();
    return new Owner(cookie, memberId, petId);
  }

  long number(MvcResult r, String path) throws Exception {
    return ((Number) JsonPath.read(r.getResponse().getContentAsString(), path)).longValue();
  }
}
