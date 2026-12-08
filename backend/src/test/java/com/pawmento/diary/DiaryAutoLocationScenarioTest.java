package com.pawmento.diary;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.family.application.port.in.*;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.map.application.port.out.*;
import com.pawmento.media.adapter.out.persistence.MediaValidationJobJpaRepository;
import com.pawmento.media.application.port.in.*;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.support.ExifFixtures;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.io.*;
import java.nio.ByteOrder;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.*;
import tools.jackson.databind.json.JsonMapper;

@PawmentoSpringTest
@TestPropertySource(properties = "pawmento.location.family-sharing-enabled=true")
@MockitoSpyBean(types = LoadAddressPort.class)
@AutoConfigureMockMvc
class DiaryAutoLocationScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired JsonMapper json;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired LeaveFamilyUseCase leave;
  @Autowired CreateMediaUploadUseCase sessions;
  @Autowired UploadMediaContentUseCase uploads;
  @Autowired ProcessMediaWorkUseCase worker;
  @Autowired LoadMediaAssetPort assets;
  @Autowired MediaValidationJobJpaRepository jobs;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired RevokeDiaryLocationConsentUseCase revoke;
  @Autowired javax.sql.DataSource dataSource;

  @Autowired
  com.pawmento.diary.application.service.RevokeDiaryLocationConsentTransaction revokeWriter;

  @Autowired com.pawmento.diary.application.port.out.DiaryMediaPort diaryMedia;
  @Autowired com.pawmento.diary.application.port.out.LockDiaryMemberLocationPort memberGate;
  @Autowired com.pawmento.diary.application.port.out.LocationDisclosureGatePort gate;
  @Autowired com.pawmento.media.application.port.out.StoreMediaUploadPort uploadStorage;
  @Autowired com.pawmento.media.adapter.out.storage.MediaStorageProperties storageProperties;
  @Autowired LoadAddressPort address;
  @Autowired DiaryLocationStorePort pins;
  long owner, pet;

  @BeforeEach
  void setup() {
    jobs.deleteAll();
    owner = member();
    pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    doReturn(Optional.of("정원")).when(address).loadByCoordinates(anyDouble(), anyDouble());
  }

  long member() {
    return members
        .signUp(tokens.command(UUID.randomUUID() + "@auto.test", "Password123!", "기록자"))
        .id();
  }

  long photo(long actor, boolean consent, boolean gps, double lat) throws Exception {
    return photo(actor, consent, gps, lat, false);
  }

  long photo(long actor, boolean consent, boolean gps, double lat, boolean legacy) throws Exception {
    byte[] bytes;
    if (gps)
      bytes =
          ExifFixtures.image("image/jpeg", ExifFixtures.tiff(lat, 127.5, ByteOrder.LITTLE_ENDIAN));
    else
      try (var in = getClass().getResourceAsStream("/media/sample.jpg")) {
        bytes = in.readAllBytes();
      }
    long id =
        sessions
            .create(
                new CreateMediaUploadCommand(
                    actor,
                    pet,
                    "DIARY_ATTACHMENT",
                    "a.jpg",
                    "image/jpeg",
                    bytes.length,
                    consent,
                    consent ? "diary-photo-location-v2" : null))
            .assetId();
    if (legacy) jdbc.update("update media_assets set location_consent_policy_version='diary-photo-location-v1' where id=?", id);
    uploads.upload(new UploadMediaContentCommand(actor, pet, id, new ByteArrayInputStream(bytes)));
    assertThat(worker.processNext()).isTrue();
    assertThat(assets.findById(id).orElseThrow().getStatus().name()).isEqualTo("READY");
    return id;
  }

  GetDiaryEntryResult diary(long actor, List<Long> ids) {
    return diaries.create(
        new CreateDiaryEntryCommand(
            actor,
            pet,
            "함께한 하루",
            LocalDate.now(),
            new DiaryWriteFeatures(ids, DiaryLocationChange.auto()),
            "기억"));
  }

  String body(Object value) throws Exception {
    return json.writeValueAsString(value);
  }

  long countPin(long diary) {
    return jdbc.queryForObject(
        "select count(*) from diary_location where diary_id=?", Long.class, diary);
  }

  String issueFamilyCode() throws Exception {
    return json.readTree(mvc.perform(post("/api/v1/families/invite-codes")
        .with(jwt().jwt(j -> j.subject("" + owner)))
        .contentType("application/json").content("{\"petId\":" + pet + "}"))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).get("code").asText();
  }

  @Test
  @DisplayName("#448-S3 #938-S5 [권한] 가족 공유 설정을 켜도 기존 기록은 작성자만 조회하고 나간 가족은 접근을 잃는다")
  void familyLocationLifecycle() throws Exception {
    long oldPhoto = photo(owner, true, true, 37.5, true);
    var automatic = diary(owner, List.of(oldPhoto));
    long newcomer = member();
    String area = "&minLatitude=30&maxLatitude=40&minLongitude=120&maxLongitude=130";
    String pinPath = "/api/v1/maps/pins?petId=" + pet + area;
    var readNew = jwt().jwt(j -> j.subject("" + newcomer));
    mvc.perform(get(pinPath).with(readNew)).andExpect(status().isForbidden());
    String code = issueFamilyCode();
    mvc.perform(post("/api/v1/families/members").with(readNew)
        .contentType("application/json").content("{\"code\":\"" + code + "\"}"))
        .andExpect(status().isOk());
    String detail = "/api/v1/diaries/" + automatic.diaryId() + "?petId=" + pet;
    mvc.perform(get(detail).with(readNew)).andExpect(status().isOk())
        .andExpect(jsonPath("$.location").isEmpty());
    mvc.perform(get("/api/v1/diaries?petId=" + pet).with(readNew))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].location").isEmpty());
    mvc.perform(get("/api/v1/diaries?petId=" + pet + "&date=" + LocalDate.now()).with(readNew))
        .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].location").isEmpty());
    mvc.perform(get(pinPath).with(readNew)).andExpect(status().isOk())
        .andExpect(jsonPath("$.pins").isEmpty());
    mvc.perform(get(detail).with(jwt().jwt(j -> j.subject("" + owner))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.location.latitude").value(37.5));
    mvc.perform(post("/api/v1/diaries/location-candidates?petId=" + pet).with(readNew)
        .contentType("application/json").content("{\"attachmentIds\":[" + oldPhoto + "],\"diaryId\":" + automatic.diaryId() + ",\"version\":0}"))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/diaries/location-consents/" + oldPhoto + "/revoke?petId=" + pet).with(readNew))
        .andExpect(status().isForbidden());
    var manual = diaries.create(new CreateDiaryEntryCommand(newcomer, pet, "가족의 이야기",
        LocalDate.of(2026, 11, 17), new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(36.5, 127.5, "함께 걷던 길")), "가족 위치"));
    mvc.perform(delete("/api/v1/families/members/me?petId=" + pet).with(readNew))
        .andExpect(status().isNoContent());
    mvc.perform(get(pinPath).with(readNew)).andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/diaries/" + manual.diaryId() + "?petId=" + pet).with(readNew))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/diaries/" + manual.diaryId() + "?petId=" + pet)
        .with(jwt().jwt(j -> j.subject("" + owner)))).andExpect(status().isOk())
        .andExpect(jsonPath("$.location").isEmpty());
    mvc.perform(get(pinPath).with(jwt().jwt(j -> j.subject("" + owner))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.pins.length()").value(1));
    code = issueFamilyCode();
    mvc.perform(post("/api/v1/families/members").with(readNew).contentType("application/json")
        .content("{\"code\":\"" + code + "\"}")).andExpect(status().isOk());
    mvc.perform(get(detail).with(readNew)).andExpect(status().isOk());
    mvc.perform(delete("/api/v1/families/members/" + newcomer + "?petId=" + pet)
        .with(jwt().jwt(j -> j.subject("" + owner)))).andExpect(status().isNoContent());
    mvc.perform(get(pinPath).with(readNew)).andExpect(status().isForbidden());
    var stored = assets.findById(oldPhoto).orElseThrow().getLocationConsent();
    assertThat(stored.policyVersion()).isEqualTo("diary-photo-location-v1");
    assertThat(stored.granted()).isTrue();
    assertThat(stored.revision()).isEqualTo(1);
    assertThat(jdbc.queryForObject("select version from diary_entries where id=?", Long.class, automatic.diaryId())).isEqualTo(automatic.version());
  }

  @Test
  @DisplayName("#938-S1 #938-S2 #938-S3 동의 대상만 위치를 받고 공유 해제 뒤에는 작성자만 조회한다")
  void sharedLocationAndRevocation() throws Exception {
    long recipient = member();
    family.save(PetFamilyMember.join(pet, recipient, Instant.now()));
    long asset = photo(owner, true, true, 37.5);
    String today = LocalDate.now().toString();
    var auth = jwt().jwt(j -> j.subject("" + owner));
    String createPath = "/api/v1/diaries?petId=" + pet;
    var payload = new java.util.HashMap<String, Object>(java.util.Map.of(
        "title", "함께 본 지도", "content", "사진의 위치", "recordedDate", today,
        "attachmentIds", List.of(asset), "location", java.util.Map.of("mode", "AUTO")));
    var privateDiary = json.readTree(mvc.perform(post(createPath).with(auth)
        .contentType("application/json").content(body(payload)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    var viewer = jwt().jwt(j -> j.subject("" + recipient));
    mvc.perform(get("/api/v1/diaries/" + privateDiary.get("diaryId").asLong() + "?petId=" + pet).with(viewer))
        .andExpect(status().isOk()).andExpect(jsonPath("$.location").isEmpty());

    String preview = locationSharePreview(owner, recipient);
    payload.put("locationShareToken", preview);
    payload.put("locationShareCandidate",
        java.util.Map.of("sourceAssetId", asset, "latitude", 37.5, "longitude", 127.5));
    var sharedDiary = json.readTree(mvc.perform(post(createPath).with(auth)
        .contentType("application/json").content(body(payload)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    long id = sharedDiary.get("diaryId").asLong();
    String path = "/api/v1/diaries/" + id + "?petId=" + pet;
    String pins = "/api/v1/maps/pins?petId=" + pet
        + "&minLatitude=30&maxLatitude=40&minLongitude=120&maxLongitude=130";
    mvc.perform(get(path).with(viewer)).andExpect(status().isOk())
        .andExpect(jsonPath("$.location.latitude").value(37.5))
        .andExpect(jsonPath("$.location.sourceAssetId").isEmpty());
    mvc.perform(get(pins).with(viewer)).andExpect(status().isOk())
        .andExpect(jsonPath("$.pins.length()").value(1))
        .andExpect(jsonPath("$.pins[0].diaryId").value(id));

    long newcomer = member();
    family.save(PetFamilyMember.join(pet, newcomer, Instant.now()));
    mvc.perform(get(path).with(jwt().jwt(j -> j.subject("" + newcomer))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.location").isEmpty());
    mvc.perform(patch(path).with(auth).contentType("application/json")
        .content(body(java.util.Map.of("version", sharedDiary.get("version").asLong(), "locationShareToken", ""))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.location.latitude").value(37.5));
    mvc.perform(get(path).with(viewer)).andExpect(status().isOk())
        .andExpect(jsonPath("$.location").isEmpty());
    mvc.perform(get(pins).with(viewer)).andExpect(status().isOk()).andExpect(jsonPath("$.pins").isEmpty());
  }

  @Test
  @DisplayName("#938-S1 [동시성] 확인한 AUTO 사진을 저장 전에 철회하면 대체 후보 동의 전에는 일기와 공유를 저장하지 않는다")
  void staleAutomaticShareCandidate() throws Exception {
    long recipient = member();
    family.save(PetFamilyMember.join(pet, recipient, Instant.now()));
    long first = photo(owner, true, true, 37.5), replacement = photo(owner, true, true, 38.5);
    var auth = jwt().jwt(j -> j.subject("" + owner));
    var payload = new java.util.HashMap<String, Object>(java.util.Map.of(
        "title", "가족과 공유", "content", "공유 위치", "recordedDate", LocalDate.now().toString(),
        "attachmentIds", List.of(first, replacement), "location", java.util.Map.of("mode", "AUTO"),
        "locationShareToken", locationSharePreview(owner, recipient)));
    String path = "/api/v1/diaries?petId=" + pet;
    mvc.perform(post(path).with(auth).contentType("application/json").content(body(payload)))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DIARY_LOCATION_SHARE_CONFLICT"));

    payload.put("locationShareCandidate",
        java.util.Map.of("sourceAssetId", first, "latitude", 37.5, "longitude", 127.5));
    revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, first));
    mvc.perform(post(path).with(auth).contentType("application/json").content(body(payload)))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DIARY_LOCATION_SHARE_CONFLICT"));
    assertThat(jdbc.queryForObject("select count(*) from diary_entries where pet_id=?", Long.class, pet))
        .as("이전 후보로 제출한 일기는 저장되지 않는다").isZero();
    assertThat(jdbc.queryForObject("select count(*) from diary_location where pet_id=?", Long.class, pet))
        .as("이전 후보로 제출한 핀은 저장되지 않는다").isZero();

    payload.put("locationShareToken", locationSharePreview(owner, recipient));
    payload.put("locationShareCandidate",
        java.util.Map.of("sourceAssetId", replacement, "latitude", 38.5, "longitude", 127.5));
    long id = json.readTree(mvc.perform(post(path).with(auth).contentType("application/json").content(body(payload)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
        .get("diaryId").asLong();
    mvc.perform(get("/api/v1/diaries/" + id + "?petId=" + pet)
        .with(jwt().jwt(j -> j.subject("" + recipient))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.location.latitude").value(38.5))
        .andExpect(jsonPath("$.location.sourceAssetId").isEmpty());
  }

  @Test
  @DisplayName("#938-S6 [동시성] 명단 확인 뒤 가족 합류 시 동의와 일기를 저장하지 않고 다시 동의받는다")
  void staleFamilySharePreview() throws Exception {
    long recipient = member();
    family.save(PetFamilyMember.join(pet, recipient, Instant.now()));
    String stale = locationSharePreview(owner, recipient);
    long newcomer = member();
    family.save(PetFamilyMember.join(pet, newcomer, Instant.now()));
    var auth = jwt().jwt(j -> j.subject("" + owner));
    String path = "/api/v1/diaries?petId=" + pet;
    var payload = new java.util.HashMap<String, Object>(java.util.Map.of(
        "title", "가족과 공유", "content", "공유 위치", "recordedDate", LocalDate.now().toString(),
        "location", java.util.Map.of("mode", "MANUAL", "latitude", 37.5, "longitude", 127.0, "placeName", "공원"),
        "locationShareToken", stale));
    mvc.perform(post(path).with(auth).contentType("application/json").content(body(payload)))
        .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("DIARY_LOCATION_SHARE_CONFLICT"));
    assertThat(jdbc.queryForObject("select count(*) from diary_entries where pet_id=?", Long.class, pet))
        .isZero();

    payload.put("locationShareToken", locationSharePreview(owner, recipient, newcomer));
    long id = json.readTree(mvc.perform(post(path).with(auth).contentType("application/json").content(body(payload)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
        .get("diaryId").asLong();
    assertThat(jdbc.queryForList(
        "select recipient_id from diary_location_shares where diary_id=?", Long.class, id))
        .containsExactlyInAnyOrder(recipient, newcomer);
  }

  private String locationSharePreview(long author, Long... recipients) throws Exception {
    var response = json.readTree(mvc.perform(post("/api/v1/diaries/location-share-preview?petId=" + pet)
        .with(jwt().jwt(j -> j.subject("" + author))))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    var ids = new java.util.ArrayList<Long>();
    response.get("recipients").forEach(value -> ids.add(value.get("memberId").asLong()));
    assertThat(ids).containsExactlyInAnyOrder(recipients);
    return response.get("token").asText();
  }

  @Test
  @DisplayName("#510-S3 위치 없이 만든 일기는 위치정보 확인자료를 남기지 않고, 사진 위치(AUTO)로 저장하면 DIARY_LOCATION·PHOTO, 지도에서 고른 위치(MANUAL)로 저장하면 DIARY_LOCATION·MANUAL 한 줄씩 남긴다")
  void diaryLocationUsage() throws Exception {
    diaries.create(
        new CreateDiaryEntryCommand(
            owner, pet, "위치 없는 날", LocalDate.now(),
            new DiaryWriteFeatures(List.of(), DiaryLocationChange.none()), "없음"));
    assertThat(usages(owner)).as("위치 없는 일기의 확인자료").isEmpty();

    diary(owner, List.of(photo(owner, true, true, 37.5)));
    diaries.create(
        new CreateDiaryEntryCommand(
            owner, pet, "고른 곳", LocalDate.now(),
            new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(36.5, 127.5, "공원")), "고름"));

    // 사진 위치는 장소 이름을 네이버로 확인하며 ADDRESS_LOOKUP도 남기므로(#510-S4) 저장 기록만 본다
    assertThat(usages(owner, "DIARY_LOCATION"))
        .as("사진 위치와 고른 위치의 확인자료")
        .containsExactly("DIARY_LOCATION,PHOTO,OPERATOR", "DIARY_LOCATION,MANUAL,OPERATOR");
  }

  @Test
  @DisplayName("#510-S4 장소 이름을 네이버로 확인하기 전에 ADDRESS_LOOKUP·NAVER 확인자료가 따로 커밋되고, 네이버 호출이 실패해도 기록은 남는다")
  void addressLookupUsage() throws Exception {
    // 네이버를 부르는 순간, 다른 커넥션(jdbc)에서 이미 기록이 보여야 커밋된 것이다
    doAnswer(call -> {
          assertThat(usages(owner, "ADDRESS_LOOKUP"))
              .as("네이버를 부르기 전의 확인자료")
              .containsExactly("ADDRESS_LOOKUP,PHOTO,NAVER");
          return Optional.of("정원");
        })
        .when(address)
        .loadByCoordinates(anyDouble(), anyDouble());
    diary(owner, List.of(photo(owner, true, true, 37.5)));

    // 이름 없이 고른 위치는 네이버로 이름을 찾는다. 호출이 실패해 저장이 실패해도 보내려 한 사실은 남는다
    doThrow(new IllegalStateException("네이버 실패(테스트)"))
        .when(address)
        .loadByCoordinates(anyDouble(), anyDouble());
    catchThrowable(
        () ->
            diaries.create(
                new CreateDiaryEntryCommand(
                    owner, pet, "이름 없는 곳", LocalDate.now(),
                    new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(36.5, 127.5, null)), "고름")));

    assertThat(usages(owner, "ADDRESS_LOOKUP"))
        .as("네이버가 실패해도 남은 확인자료")
        .containsExactly("ADDRESS_LOOKUP,PHOTO,NAVER", "ADDRESS_LOOKUP,MANUAL,NAVER");
  }

  @Test
  @DisplayName("#510-S6 가족이 다이어리 상세·목록으로 다른 가족의 위치를 받으면 조회 뒤 그 위치를 보여 준 확인자료가 같은 날 한 줄만 남고, 내 일기에는 남지 않는다")
  void diaryFamilyViewUsage() throws Exception {
    long viewer = member();
    family.save(PetFamilyMember.join(pet, viewer, Instant.now()));
    var manual =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner, pet, "고른 곳", LocalDate.now(),
                new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(36.5, 127.5, "공원")), "고름"));
    jdbc.update("insert into diary_location_shares values (?,?,?,CURRENT_TIMESTAMP)",
        manual.diaryId(), viewer, "diary-family-location-v1");
    var readViewer = jwt().jwt(j -> j.subject("" + viewer));

    // 목록만 먼저 불러, 상세가 남긴 줄에 가려지지 않고 목록 경로도 기록하는지 본다
    mvc.perform(get("/api/v1/diaries?petId=" + pet).with(readViewer)).andExpect(status().isOk());
    assertThat(usages(owner, "FAMILY_VIEW")).as("목록으로 본 가족 위치").containsExactly("FAMILY_VIEW,MANUAL,FAMILY");

    for (int call = 0; call < 3; call++) {
      mvc.perform(get("/api/v1/diaries/" + manual.diaryId() + "?petId=" + pet).with(readViewer))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.location.latitude").value(36.5));
      mvc.perform(get("/api/v1/diaries?petId=" + pet).with(readViewer)).andExpect(status().isOk());
    }
    mvc.perform(
            get("/api/v1/diaries/" + manual.diaryId() + "?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + owner))))
        .andExpect(status().isOk());

    assertThat(usages(owner, "FAMILY_VIEW"))
        .as("상세·목록을 세 번씩 받아도 하루 한 줄이고, 주인이 자기 일기를 본 것은 남지 않는다")
        .containsExactly("FAMILY_VIEW,MANUAL,FAMILY");
    assertThat(
            jdbc.queryForObject(
                "select recipient_member_id from location_usage_records where member_id = ? and purpose = 'FAMILY_VIEW'",
                Long.class,
                owner))
        .as("받은 회원")
        .isEqualTo(viewer);
    assertThat(usages(viewer, "FAMILY_VIEW")).as("본 가족의 확인자료").isEmpty();
  }

  List<String> usages(long memberId) {
    return jdbc.queryForList(
        "select purpose || ',' || source || ',' || recipient from location_usage_records where member_id = ? order by id",
        String.class,
        memberId);
  }

  List<String> usages(long memberId, String purpose) {
    return jdbc.queryForList(
        "select purpose || ',' || source || ',' || recipient from location_usage_records"
            + " where member_id = ? and purpose = ? order by id",
        String.class,
        memberId,
        purpose);
  }

  @Test
  @DisplayName("#44-S1 첫 유효 후보·미리보기·AUTO 핀·본문 수정·사진 순서 변경을 연결한다")
  void automaticWriteAndReorder() throws Exception {
    long a = photo(owner, true, true, 37.5), b = photo(owner, true, true, 38.5);
    mvc.perform(
            post("/api/v1/diaries/location-candidates?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + owner)))
                .contentType("application/json")
                .content(body(Map.of("attachmentIds", List.of(a, b)))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sourceAssetId").value(a))
        .andExpect(jsonPath("$.latitude").value(37.5));
    verifyNoInteractions(address);
    var d = diary(owner, List.of(a, b));
    assertThat(d.location().mode()).isEqualTo("AUTO");
    assertThat(
            jdbc.queryForMap(
                "select source,source_asset_id,source_revision from diary_location where"
                    + " diary_id=?",
                d.diaryId()))
        .containsEntry("source", "PHOTO_EXIF")
        .containsEntry("source_asset_id", a)
        .containsEntry("source_revision", 0L);
    mvc.perform(
            patch("/api/v1/diaries/" + d.diaryId() + "?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + owner)))
                .contentType("application/json")
                .content(body(Map.of("content", "다음 하루", "version", 0))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.location.sourceAssetId").value(a));
    verify(address, times(1)).loadByCoordinates(anyDouble(), anyDouble());
    mvc.perform(
            patch("/api/v1/diaries/" + d.diaryId() + "?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + owner)))
                .contentType("application/json")
                .content(body(Map.of("attachmentIds", List.of(b, a), "version", 1))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.location.sourceAssetId").value(b));
    assertThat(
            jdbc.queryForObject(
                "select source_revision from diary_location where diary_id=?",
                Long.class,
                d.diaryId()))
        .isEqualTo(2);
  }

  @Test
  @DisplayName("#44-S8 [권한] 수정 미리보기는 작성자·기대 버전·현재 가족을 확인하고 외부 조회를 하지 않는다")
  void candidateAccessAndVersion() throws Exception {
    long a = photo(owner, true, true, 37.5);
    var d = diary(owner, List.of(a));
    long other = member();
    family.save(PetFamilyMember.join(pet, other, Instant.now()));
    clearInvocations(address);
    for (long actor : new long[] {owner, other})
      mvc.perform(
              post("/api/v1/diaries/location-candidates?petId=" + pet)
                  .with(jwt().jwt(j -> j.subject("" + actor)))
                  .contentType("application/json")
                  .content(
                      body(
                          Map.of(
                              "attachmentIds", List.of(a), "diaryId", d.diaryId(), "version", 3))))
          .andExpect(actor == owner ? status().isConflict() : status().isForbidden());
    mvc.perform(
            post("/api/v1/diaries/location-candidates?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + owner)))
                .contentType("application/json")
                .content(body(Map.of("attachmentIds", List.of(a), "diaryId", d.diaryId()))))
        .andExpect(status().isBadRequest());
    verifyNoInteractions(address);
  }

  @Test
  @DisplayName("#44-S3 미동의 AUTO는 거부하고 동의했지만 GPS 없는 사진은 AUTO 의도만 저장한다")
  void consentWithoutGps() throws Exception {
    long no = photo(owner, false, false, 0);
    assertThatThrownBy(() -> diary(owner, List.of(no)))
        .isInstanceOf(com.pawmento.global.exception.StateConflictException.class);
    long yes = photo(owner, true, false, 0);
    var d = diary(owner, List.of(yes));
    assertThat(d.location().mode()).isEqualTo("AUTO");
    assertThat(d.location().latitude()).isNull();
    assertThat(countPin(d.diaryId())).isZero();
    verifyNoInteractions(address);
  }

  @Test
  @DisplayName("#44-S11 명시적 철회는 모든 연결 AUTO를 재계산하며 반복 철회·수동 위치·본문·첨부는 보존한다")
  void revokeAllLinkedAuto() throws Exception {
    long a = photo(owner, true, true, 37.5), b = photo(owner, true, true, 38.5);
    var first = diary(owner, List.of(a, b));
    var second = diary(owner, List.of(a));
    var manual =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner,
                pet,
                "수동",
                LocalDate.now(),
                new DiaryWriteFeatures(
                    List.of(a), DiaryLocationChange.manual(35.0, 126.0, "수동 공원")),
                "수동 기록"));
    long recipient = member();
    family.save(PetFamilyMember.join(pet, recipient, Instant.now()));
    jdbc.update("insert into diary_location_shares values (?,?,?,CURRENT_TIMESTAMP)",
        first.diaryId(), recipient, "diary-family-location-v1");
    String path = "/api/v1/diaries/" + first.diaryId() + "?petId=" + pet;
    var viewer = jwt().jwt(j -> j.subject("" + recipient));
    mvc.perform(get(path).with(viewer)).andExpect(status().isOk())
        .andExpect(jsonPath("$.location.latitude").value(37.5));
    clearInvocations(address);
    revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a));
    assertThat(
            jdbc.queryForObject(
                "select source_asset_id from diary_location where diary_id=?",
                Long.class,
                first.diaryId()))
        .isEqualTo(b);
    mvc.perform(get(path).with(jwt().jwt(j -> j.subject("" + owner))))
        .andExpect(status().isOk()).andExpect(jsonPath("$.location.latitude").value(38.5));
    mvc.perform(get(path).with(viewer)).andExpect(status().isOk())
        .andExpect(jsonPath("$.location").isEmpty());
    mvc.perform(get("/api/v1/maps/pins?petId=" + pet
        + "&minLatitude=30&maxLatitude=40&minLongitude=120&maxLongitude=130").with(viewer))
        .andExpect(status().isOk()).andExpect(jsonPath("$.pins").isEmpty());
    assertThat(countPin(second.diaryId())).isZero();
    assertThat(countPin(manual.diaryId())).isEqualTo(1);
    assertThat(assets.findById(a).orElseThrow().getLocationConsent().granted()).isFalse();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from media_asset_location where asset_id=?", Long.class, a))
        .isZero();
    long version =
        jdbc.queryForObject(
            "select version from diary_entries where id=?", Long.class, first.diaryId());
    revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a));
    assertThat(
            jdbc.queryForObject(
                "select version from diary_entries where id=?", Long.class, first.diaryId()))
        .isEqualTo(version);
    assertThat(assets.findById(a).orElseThrow().getStatus().name()).isEqualTo("READY");
    verifyNoInteractions(address);
  }

  @Test
  @DisplayName("#44-S8 [권한] 가족 나가기만으로 위치를 변경하지 않으며 나간 회원의 철회 요청은 거부한다")
  void departedFamilyPreservesLocation() throws Exception {
    long writer = member();
    family.save(PetFamilyMember.join(pet, writer, Instant.now()));
    long a = photo(writer, true, true, 37.5);
    var d = diary(writer, List.of(a));
    leave.leave(new LeaveFamilyCommand(writer, pet));
    assertThat(countPin(d.diaryId())).isEqualTo(1);
    assertThatThrownBy(() -> revoke.revoke(new RevokeDiaryLocationConsentCommand(writer, pet, a)))
        .isInstanceOf(com.pawmento.global.exception.PermissionDeniedException.class);
    assertThat(assets.findById(a).orElseThrow().getLocationConsent().granted()).isTrue();
  }

  @Test
  @DisplayName("#44-S7 [장애] 철회의 지도 반영 실패는 동의·후보·부모·핀을 함께 롤백한다")
  void revokeRollsBackWithPin() throws Exception {
    long a = photo(owner, true, true, 37.5);
    var d = diary(owner, List.of(a));
    doThrow(new IllegalStateException("map failure")).when(pins).remove(d.diaryId());
    try {
      assertThatThrownBy(() -> revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a)))
          .isInstanceOf(IllegalStateException.class);
    } finally {
      reset(pins);
    }
    assertThat(assets.findById(a).orElseThrow().getLocationConsent().granted()).isTrue();
    assertThat(countPin(d.diaryId())).isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select version from diary_entries where id=?", Long.class, d.diaryId()))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "select count(*) from media_asset_location where asset_id=?", Long.class, a))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("#44-S7 [동시성] 조회 선행 시 실제 공유 잠금이 철회를 기다리게 하며 철회 이후에는 좌표를 재전송하지 않는다")
  void disclosureGateOrdersRevocation() throws Exception {
    long a = photo(owner, true, true, 37.5);
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var revoking = new CountDownLatch(1);
    doAnswer(
            inv -> {
              assertThat(
                      org.springframework.transaction.support.TransactionSynchronizationManager
                          .isActualTransactionActive())
                  .isFalse();
              entered.countDown();
              assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
              return Optional.of("공원");
            })
        .when(address)
        .loadByCoordinates(anyDouble(), anyDouble());
    var pool = Executors.newFixedThreadPool(2);
    try {
      var writing = pool.submit(() -> diary(owner, List.of(a)));
      assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
      var withdrawing =
          pool.submit(
              () -> {
                revoking.countDown();
                revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a));
              });
      assertThat(revoking.await(2, TimeUnit.SECONDS)).isTrue();
      assertThatThrownBy(() -> withdrawing.get(200, TimeUnit.MILLISECONDS))
          .isInstanceOf(TimeoutException.class);
      release.countDown();
      var d = writing.get(5, TimeUnit.SECONDS);
      withdrawing.get(5, TimeUnit.SECONDS);
      assertThat(countPin(d.diaryId())).isZero();
      clearInvocations(address);
      assertThatThrownBy(() -> diary(owner, List.of(a)))
          .isInstanceOf(com.pawmento.global.exception.StateConflictException.class);
      verifyNoInteractions(address);
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("#44-S7 [동시성] 상태 확인 직후 DB 세션이 끊겨도 외부 조회 종료 전에 철회가 커밋되지 않는다")
  void disconnectedSessionKeepsDurableReservation() throws Exception {
    long a = photo(owner, true, true, 37.5);
    var checked = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    var checks = new java.util.concurrent.atomic.AtomicInteger();
    doAnswer(
            inv -> {
              inv.callRealMethod();
              if (checks.incrementAndGet() == 2) {
                checked.countDown();
                assertThat(resume.await(15, TimeUnit.SECONDS)).isTrue();
              }
              return null;
            })
        .when(gate)
        .requireHealthy();
    var pool = Executors.newFixedThreadPool(2);
    try {
      var writing = pool.submit(() -> diary(owner, List.of(a)));
      assertThat(checked.await(5, TimeUnit.SECONDS)).isTrue();
      // 회원 위치 게이트(#776)는 예약 행이 없어 세션이 끊기면 풀린다. 둘 다 끊어 철회가 반려동물 게이트의 예약에서 막히는지 본다
      assertThat(
              jdbc.queryForList(
                  "select pg_terminate_backend(a.pid) as killed from pg_stat_activity a join"
                      + " pg_locks l using(pid) where"
                      + " a.application_name in ('pawmento-diary-disclosure', 'pawmento-member-location-gate')"
                      + " and l.locktype='advisory' and l.granted",
                  Boolean.class))
          .hasSize(2)
          .containsOnly(true);
      var withdrawal =
          pool.submit(() -> revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a)));
      assertThatThrownBy(() -> withdrawal.get(8, TimeUnit.SECONDS))
          .hasCauseInstanceOf(
              com.pawmento.diary.application.exception.DiaryLocationGateUnavailableException.class);
      assertThat(assets.findById(a).orElseThrow().getLocationConsent().granted()).isTrue();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from diary_location_disclosure_gate where pet_id=?",
                  Long.class,
                  pet))
          .isEqualTo(1);
      verifyNoInteractions(address);
      resume.countDown();
      assertThatThrownBy(() -> writing.get(5, TimeUnit.SECONDS))
          .hasCauseInstanceOf(
              com.pawmento.diary.application.exception.DiaryLocationGateUnavailableException.class);
      // 실행이 끝난 뒤에만 예약을 제거하고 후속 철회를 허용한다.
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from diary_location_disclosure_gate where pet_id=?",
                  Long.class,
                  pet))
          .isZero();
      revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a));
      clearInvocations(address);
      assertThatThrownBy(() -> diary(owner, List.of(a)))
          .isInstanceOf(com.pawmento.global.exception.StateConflictException.class);
      verifyNoInteractions(address);
    } finally {
      resume.countDown();
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("#44-S7 [장애] 예약 DELETE만 취소돼도 잠금 세션을 폐기해 다른 인스턴스가 철회를 재시도한다")
  void cancelledDeleteDoesNotReturnLockedSessionToPool() throws Exception {
    long a = photo(owner, true, true, 37.5);
    var d = diary(owner, List.of(a));
    String fault = "gate_delete_fault_" + pet;
    jdbc.execute("create sequence " + fault);
    jdbc.execute(
        "create function "
            + fault
            + "() returns trigger language plpgsql as $$ begin "
            + "if nextval('"
            + fault
            + "')=1 then raise exception 'forced statement cancellation' using errcode='57014'; end"
            + " if; return old; end $$");
    jdbc.execute(
        "create trigger "
            + fault
            + " before delete on diary_location_disclosure_gate for each row when (old.pet_id="
            + pet
            + ") execute function "
            + fault
            + "()");
    var originalPid = new java.util.concurrent.atomic.AtomicLong();
    var peer =
        new com.pawmento.diary.adapter.out.persistence.DiaryLocationDisclosureGate(dataSource);
    try {
      assertThatThrownBy(
              () ->
                  gate.execute(
                      pet,
                      () -> {
                        originalPid.set(
                            jdbc.queryForObject(
                                "select pid from pg_locks where locktype='advisory' and granted and"
                                    + " database=(select oid from pg_database where"
                                    + " datname=current_database()) and"
                                    + " classid::bigint=((hashtextextended('diary-disclosure:' ||"
                                    + " cast(? as text),0)>>32)&4294967295) and"
                                    + " objid::bigint=(hashtextextended('diary-disclosure:' ||"
                                    + " cast(? as text),0)&4294967295)",
                                Long.class,
                                pet,
                                pet));
                        return null;
                      }))
          .isInstanceOf(
              com.pawmento.diary.application.exception.DiaryLocationGateUnavailableException.class);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from diary_location_disclosure_gate where pet_id=?",
                  Long.class,
                  pet))
          .isZero();
      var peerRevocation =
          new com.pawmento.diary.application.service.RevokeDiaryLocationConsentService(
              peer, revokeWriter, diaryMedia, memberGate);
      peerRevocation.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, a));
      assertThat(assets.findById(a).orElseThrow().getLocationConsent().granted()).isFalse();
      assertThat(countPin(d.diaryId())).isZero();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from pg_locks where pid=? and locktype='advisory'",
                  Long.class,
                  originalPid.get()))
          .isZero();
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from pg_stat_activity where pid=?",
                  Long.class,
                  originalPid.get()))
          .isZero();
    } finally {
      peer.close();
      jdbc.execute("drop trigger " + fault + " on diary_location_disclosure_gate");
      jdbc.execute("drop function " + fault + "()");
      jdbc.execute("drop sequence " + fault);
    }
  }

  @Test
  @DisplayName("#44-S7 [장애] 공유 잠금 시간 초과는 외부 전송과 저장 없이 실패하며 해제 후 재시도할 수 있다")
  void gateTimeoutFailsClosedAndRecovers() throws Exception {
    long a = photo(owner, true, true, 37.5);
    var held = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    var pool = Executors.newSingleThreadExecutor();
    try {
      var holding =
          pool.submit(
              () ->
                  gate.execute(
                      pet,
                      () -> {
                        held.countDown();
                        try {
                          assertThat(release.await(12, TimeUnit.SECONDS)).isTrue();
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                          throw new RuntimeException(e);
                        }
                        return null;
                      }));
      assertThat(held.await(3, TimeUnit.SECONDS)).isTrue();
      mvc.perform(
              post("/api/v1/diaries?petId=" + pet)
                  .with(jwt().jwt(j -> j.subject("" + owner)))
                  .contentType("application/json")
                  .content(
                      body(
                          Map.of(
                              "title",
                              "하루",
                              "content",
                              "기억",
                              "recordedDate",
                              LocalDate.now().toString(),
                              "attachmentIds",
                              List.of(a),
                              "location",
                              Map.of("mode", "AUTO")))))
          .andExpect(status().isServiceUnavailable());
      verifyNoInteractions(address);
      assertThat(
              jdbc.queryForObject(
                  "select count(*) from diary_entries where pet_id=?", Long.class, pet))
          .isZero();
      release.countDown();
      holding.get(3, TimeUnit.SECONDS);
      assertThat(diary(owner, List.of(a)).location().mode()).isEqualTo("AUTO");
    } finally {
      release.countDown();
      pool.shutdownNow();
    }
  }

  @Test
  @DisplayName("#33-S13 [동시성] 철회된 PENDING 업로드와 지연 수신은 처리로 넘어가지 않고 원본을 정리한다")
  void pendingAndReceivingRevocation() throws Exception {
    byte[] bytes =
        ExifFixtures.image("image/jpeg", ExifFixtures.tiff(37.5, 127.5, ByteOrder.LITTLE_ENDIAN));
    assertRevocationBeforeReceiverRegistration(bytes);
    long pending =
        sessions
            .create(
                new CreateMediaUploadCommand(
                    owner,
                    pet,
                    "DIARY_ATTACHMENT",
                    "p.jpg",
                    "image/jpeg",
                    bytes.length,
                    true,
                    "diary-photo-location-v2"))
            .assetId();
    revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, pending));
    mvc.perform(
            multipart("/api/v1/media/" + pending + "/content?petId=" + pet)
                .file(new MockMultipartFile("file", "p.jpg", "image/jpeg", bytes))
                .with(jwt().jwt(j -> j.subject("" + owner)))
                .header("Origin", "http://localhost")
                .header("X-Pawmento-Upload", "1"))
        .andExpect(status().isConflict());
    jobs.deleteAll();
    long receiving =
        sessions
            .create(
                new CreateMediaUploadCommand(
                    owner,
                    pet,
                    "DIARY_ATTACHMENT",
                    "r.jpg",
                    "image/jpeg",
                    bytes.length,
                    true,
                    "diary-photo-location-v2"))
            .assetId();
    var waiting = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    var pool = Executors.newSingleThreadExecutor();
    InputStream delayed =
        new ByteArrayInputStream(bytes) {
          boolean first = true;

          @Override
          public synchronized int read(byte[] b, int off, int len) {
            if (first) {
              first = false;
              waiting.countDown();
              try {
                resume.await(5, TimeUnit.SECONDS);
              } catch (InterruptedException e) {
                throw new RuntimeException(e);
              }
            }
            return super.read(b, off, len);
          }
        };
    try {
      var upload =
          pool.submit(
              () -> uploads.upload(new UploadMediaContentCommand(owner, pet, receiving, delayed)));
      assertThat(waiting.await(5, TimeUnit.SECONDS)).isTrue();
      revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, receiving));
      resume.countDown();
      assertThatThrownBy(() -> upload.get(5, TimeUnit.SECONDS))
          .isInstanceOf(ExecutionException.class)
          .hasCauseInstanceOf(com.pawmento.global.exception.StateConflictException.class);
      assertThat(assets.findById(receiving).orElseThrow().getStatus().name()).isEqualTo("REJECTED");
      assertThat(jobs.findById(receiving)).isEmpty();
    } finally {
      resume.countDown();
      pool.shutdownNow();
    }
  }

  private void assertRevocationBeforeReceiverRegistration(byte[] bytes) throws Exception {
    long id =
        sessions
            .create(
                new CreateMediaUploadCommand(
                    owner,
                    pet,
                    "DIARY_ATTACHMENT",
                    "gap.jpg",
                    "image/jpeg",
                    bytes.length,
                    true,
                    "diary-photo-location-v2"))
            .assetId();
    String key = assets.findById(id).orElseThrow().getTemporaryStorageKey();
    var file = storageProperties.root().resolve("tmp/uploads").resolve(key + ".upload");
    var claimed = new CountDownLatch(1);
    var resume = new CountDownLatch(1);
    doAnswer(
            inv -> {
              claimed.countDown();
              assertThat(resume.await(5, TimeUnit.SECONDS)).isTrue();
              return inv.callRealMethod();
            })
        .when(uploadStorage)
        .store(eq(key), any(), anyLong(), any());
    var pool = Executors.newSingleThreadExecutor();
    var input = spy(new ByteArrayInputStream(bytes));
    try {
      var receiving =
          pool.submit(() -> uploads.upload(new UploadMediaContentCommand(owner, pet, id, input)));
      assertThat(claimed.await(3, TimeUnit.SECONDS)).isTrue();
      assertThat(assets.findById(id).orElseThrow().getStatus().name()).isEqualTo("UPLOADING");
      revoke.revoke(new RevokeDiaryLocationConsentCommand(owner, pet, id));
      assertThat(file).doesNotExist();
      resume.countDown();
      assertThatThrownBy(() -> receiving.get(5, TimeUnit.SECONDS))
          .hasCauseInstanceOf(com.pawmento.global.exception.StateConflictException.class);
      assertThat(file).doesNotExist();
      verifyNoInteractions(input);
      assertThat(jobs.findById(id)).isEmpty();
    } finally {
      resume.countDown();
      pool.shutdownNow();
      reset(uploadStorage);
    }
  }
}
