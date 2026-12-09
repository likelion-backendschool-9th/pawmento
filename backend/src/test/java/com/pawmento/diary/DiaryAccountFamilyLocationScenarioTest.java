package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.family.application.port.in.LeaveFamilyCommand;
import com.pawmento.family.application.port.in.LeaveFamilyUseCase;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.media.application.port.in.CreateMediaUploadCommand;
import com.pawmento.media.application.port.in.CreateMediaUploadUseCase;
import com.pawmento.media.application.port.in.ProcessMediaWorkUseCase;
import com.pawmento.media.application.port.in.UploadMediaContentCommand;
import com.pawmento.media.application.port.in.UploadMediaContentUseCase;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.domain.MediaUploadStatus;
import com.pawmento.media.support.ExifFixtures;
import com.pawmento.member.application.port.in.AgreeLocationConsentCommand;
import com.pawmento.member.application.port.in.AgreeLocationConsentUseCase;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.io.ByteArrayInputStream;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

@PawmentoSpringTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
    "pawmento.location.family-sharing-enabled=true",
    "pawmento.location.family-account-consent-version=1",
    "pawmento.location.family-revocation-history-since=2020-01-01T00:00:00Z"
})
class DiaryAccountFamilyLocationScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired LeaveFamilyUseCase leave;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired AgreeLocationConsentUseCase agree;
  @Autowired RevokeLocationConsentUseCase revoke;
  @Autowired JsonMapper json;
  @Autowired CreateMediaUploadUseCase mediaSessions;
  @Autowired UploadMediaContentUseCase uploads;
  @Autowired ProcessMediaWorkUseCase worker;
  @Autowired LoadMediaAssetPort mediaAssets;

  long owner;
  long pet;
  LocalDate date;

  @BeforeEach
  void prepare() {
    owner = member();
    pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    date = LocalDate.now();
  }

  @Test
  @DisplayName("#1049-S3 현재 접근 권한이 있는 가족은 합류 전 위치와 핀을 보고, 다른 반려동물의 가족과 나간 가족은 보지 못한다")
  void currentFamilyAccessControlsHistoricLocations() throws Exception {
    agree();
    long diary = diary("함께 걷던 길");
    long viewer = member();
    long otherPet = pets.createReadyPet(owner, "나무", "DOG", null).petId();
    family.save(PetFamilyMember.join(otherPet, viewer, Instant.now()));
    assertCannotRead(viewer, diary);

    join(viewer);
    assertVisible(viewer, diary, "함께 걷던 길");
    assertPinIds(viewer, diary);
    leave.leave(new LeaveFamilyCommand(viewer, pet));
    assertCannotRead(viewer, diary);
  }

  @Test
  @DisplayName("#1049-S4 제공 동의가 있으면 이전 공유 여부에 관계없이 읽고, 이력을 확인할 수 없는 위치는 숨긴다")
  void accountConsentReplacesOldRecipientLists() throws Exception {
    long shared = legacyDiary("예전에 공유한 길");
    long unshared = legacyDiary("공유하지 않았던 길");
    long unverified = legacyDiary("이력이 없는 예전 장소");
    long viewer = member();
    long previousRecipient = member();
    join(previousRecipient);
    join(viewer);
    for (long id : List.of(shared, unverified)) {
      jdbc.update("""
          insert into diary_location_shares (diary_id, recipient_id, notice_version, consented_at)
          values (?, ?, 'legacy', now())
          """, id, previousRecipient);
    }
    jdbc.update("update diary_location set created_at = timestamptz '2019-01-01 00:00:00Z' where diary_id = ?",
        unverified);
    assertHidden(previousRecipient, shared);
    assertPinIds(previousRecipient);

    agree();
    // 이미 저장된 AUTO 원본·핀의 형태를 넣는다. 위치나 사진 재저장을 요구하지 않는 조회 시나리오다.
    jdbc.update("""
        update diary_entries set location_mode='AUTO', location_source_asset_id=9001, location_consent_revision=1
        where id=?
        """, unshared);
    jdbc.update("update diary_location set source='PHOTO_EXIF', source_asset_id=9001 where diary_id=?", unshared);
    for (long reader : List.of(viewer, previousRecipient)) {
      assertVisible(reader, shared, "예전에 공유한 길");
      assertVisible(reader, unshared, "공유하지 않았던 길");
      assertHidden(reader, unverified);
      assertPinIds(reader, shared, unshared);
    }
    for (String filter : List.of("", "&date=" + date)) {
      mvc.perform(get("/api/v1/diaries?petId=" + pet + filter).with(auth(viewer)))
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.items[?(@.location.placeName)].location.placeName",
              containsInAnyOrder("예전에 공유한 길", "공유하지 않았던 길")));
    }
  }

  @Test
  @DisplayName("#1049-S6 동의 재제출은 제공을 유지하고 실제 철회 뒤 재동의는 예전 위치를 되살리지 않는다")
  void onlyActualRevocationStopsOldLocations() throws Exception {
    agree();
    long diary = legacyDiary("철회 전 장소");
    long viewer = member();
    join(viewer);
    agree();
    assertVisible(viewer, diary, "철회 전 장소");
    assertPinIds(viewer, diary);
    assertThat(jdbc.queryForObject("""
        select count(*) from location_usage_records
        where member_id=? and purpose='FAMILY_VIEW' and recipient='FAMILY'
        """, Long.class, owner)).isPositive();

    long oldPhoto = photo(37.25);
    revoke.revoke(owner);
    assertHidden(viewer, diary);
    assertPinIds(viewer);
    agree();
    jdbc.update("update diary_location set created_at = now() where diary_id = ?", diary);
    long newDiary = diary("재동의 뒤 장소");
    long freshPhoto = photo(37.75);
    long newAuto = writeDiary(Map.of("mode", "AUTO"), issueProof(), List.of(oldPhoto, freshPhoto));
    assertHidden(viewer, diary);
    assertVisible(viewer, newDiary, "재동의 뒤 장소");
    mvc.perform(get(detailPath(newAuto)).with(auth(viewer))).andExpect(status().isOk())
        .andExpect(jsonPath("$.location.latitude").value(37.75));
    assertPinIds(viewer, newDiary, newAuto);
  }

  @Test
  @DisplayName("#1120-S1 확인값으로 저장한 수동 위치와 사진 대표 위치를 현재 가족이 조회한다")
  void verifiedWritesExposeManualAndAutomaticPins() throws Exception {
    agree();
    long viewer = member();
    join(viewer);
    String proof = issueProof();
    long manual = writeDiary(manualLocation("직접 고른 장소"), proof, null);
    long auto = writeDiary(Map.of("mode", "AUTO"), proof, List.of(photo(37.2)));
    assertVisible(viewer, manual, "직접 고른 장소");
    mvc.perform(get(detailPath(auto)).with(auth(viewer))).andExpect(status().isOk())
        .andExpect(jsonPath("$.location.latitude").value(37.2));
    assertPinIds(viewer, manual, auto);
  }

  @Test
  @DisplayName("#1120-S2 누락·만료·다른 대상·이전 세대의 확인값은 거절하고 구버전의 무위치 요청은 저장한다")
  void oldAndInvalidConfirmationsCannotWriteLocations() throws Exception {
    agree();
    String proof = issueProof();
    long otherPet = pets.createReadyPet(owner, "다른 아이", "DOG", null).petId();
    long reader = member();
    join(reader);
    agree.agree(new AgreeLocationConsentCommand(reader, 1));
    rejectLocation(pet, owner, null);
    rejectLocation(otherPet, owner, proof);
    rejectLocation(pet, reader, proof);
    jdbc.update("update diary_location_write_proofs set expires_at=now() - interval '1 minute' where author_id=?", owner);
    rejectLocation(pet, owner, proof);
    String previous = issueProof();
    agree();
    rejectLocation(pet, owner, previous);

    writeDiary(null, null, List.of(photo(37.2)));
    writeDiary(Map.of("mode", "NONE"), null, null);
    assertPinIds(reader);
    assertThat(jdbc.queryForObject("select count(*) from diary_entries where pet_id in (?,?)",
        Long.class, pet, otherPet)).isEqualTo(2L);
  }

  @Test
  @DisplayName("#1120-S3 위치를 생략한 AUTO 일기의 첨부 교체는 확인값을 검증하고 현재 가족에게 갱신된 핀을 제공한다")
  void replaceAutomaticPhotoWithLocationOmitted() throws Exception {
    agree();
    String proof = issueProof();
    long diary = writeDiary(Map.of("mode", "AUTO"), proof, List.of(photo(37.2)));
    jdbc.update("delete from diary_location_write_evidence where diary_id=?", diary);
    long previousRecipient = member();
    long viewer = member();
    join(previousRecipient);
    join(viewer);
    jdbc.update("""
        insert into diary_location_shares (diary_id, recipient_id, notice_version, consented_at)
        values (?, ?, 'legacy', now())
        """, diary, previousRecipient);
    mvc.perform(patch(detailPath(diary)).with(auth(owner)).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("version", 0, "content", "본문만 수정"))))
        .andExpect(status().isOk());

    long replacement = photo(37.75);
    mvc.perform(patch(detailPath(diary)).with(auth(owner)).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("version", 1, "attachmentIds", List.of(replacement)))))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DIARY_LOCATION_WRITE_PROOF_REQUIRED"));
    mvc.perform(get(detailPath(diary)).with(auth(viewer))).andExpect(status().isOk())
        .andExpect(jsonPath("$.location.latitude").value(37.2));

    mvc.perform(patch(detailPath(diary)).with(auth(owner)).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("version", 1, "attachmentIds", List.of(replacement),
            "locationWriteProof", proof)))).andExpect(status().isOk());
    long newcomer = member();
    join(newcomer);
    for (long reader : List.of(previousRecipient, viewer, newcomer)) {
      mvc.perform(get(detailPath(diary)).with(auth(reader))).andExpect(status().isOk())
          .andExpect(jsonPath("$.location.latitude").value(37.75));
      assertPinIds(reader, diary);
    }
  }

  private String issueProof() throws Exception {
    var response = mvc.perform(post("/api/v1/diaries/location-write-proof?petId=" + pet)
        .with(auth(owner))).andExpect(status().isOk())
        .andExpect(jsonPath("$.accountBased").value(true)).andReturn().getResponse();
    return json.readTree(response.getContentAsString()).get("token").asText();
  }

  private static Map<String, Object> manualLocation(String place) {
    return Map.of("mode", "MANUAL", "latitude", 37.5, "longitude", 127.5, "placeName", place);
  }

  private String writeBody(Map<String, Object> location, String proof, List<Long> attachments)
      throws Exception {
    var body = new LinkedHashMap<String, Object>();
    body.put("recordedDate", date.toString());
    body.put("title", "제목");
    body.put("content", "일기 내용");
    if (location != null) body.put("location", location);
    if (proof != null) body.put("locationWriteProof", proof);
    if (attachments != null) body.put("attachmentIds", attachments);
    return json.writeValueAsString(body);
  }

  private long writeDiary(Map<String, Object> location, String proof, List<Long> attachments)
      throws Exception {
    var response = mvc.perform(post("/api/v1/diaries?petId=" + pet).with(auth(owner))
        .contentType(MediaType.APPLICATION_JSON).content(writeBody(location, proof, attachments)))
        .andExpect(status().isCreated()).andReturn().getResponse();
    return json.readTree(response.getContentAsString()).get("diaryId").asLong();
  }

  private void rejectLocation(long targetPet, long actor, String proof) throws Exception {
    mvc.perform(post("/api/v1/diaries?petId=" + targetPet).with(auth(actor))
        .contentType(MediaType.APPLICATION_JSON)
        .content(writeBody(manualLocation("저장되지 않을 장소"), proof, null)))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("DIARY_LOCATION_WRITE_PROOF_REQUIRED"));
  }

  private long photo(double latitude) throws Exception {
    byte[] bytes = ExifFixtures.image("image/jpeg",
        ExifFixtures.tiff(latitude, 127.5, ByteOrder.LITTLE_ENDIAN));
    long asset = mediaSessions.create(new CreateMediaUploadCommand(
        owner, pet, "DIARY_ATTACHMENT", "a.jpg", "image/jpeg", bytes.length, null, null)).assetId();
    uploads.upload(new UploadMediaContentCommand(owner, pet, asset, new ByteArrayInputStream(bytes)));
    for (int attempt = 0; attempt < 20 && mediaAssets.findById(asset).orElseThrow().getStatus()
        == MediaUploadStatus.PROCESSING; attempt++) {
      assertThat(worker.processNext()).isTrue();
    }
    assertThat(mediaAssets.findById(asset).orElseThrow().getStatus()).isEqualTo(MediaUploadStatus.READY);
    return asset;
  }

  private long diary(String place) throws Exception {
    return writeDiary(manualLocation(place), issueProof(), null);
  }

  private long legacyDiary(String place) {
    long diary = diaries.create(new CreateDiaryEntryCommand(owner, pet, "일기 내용", date,
        "제목")).diaryId();
    jdbc.update("""
        update diary_entries set location_mode='MANUAL', location_latitude=37.5,
          location_longitude=127.5, location_place_name=? where id=?
        """, place, diary);
    jdbc.update("""
        insert into diary_location (diary_id, pet_id, created_by, latitude, longitude, place_name,
          created_at, updated_at) values (?, ?, ?, 37.5, 127.5, ?, now(), now())
        """, diary, pet, owner, place);
    return diary;
  }

  private long member() {
    return members.signUp(tokens.command(UUID.randomUUID() + "@location.test", "Password123!", "보호자")).id();
  }

  private void join(long member) {
    family.save(PetFamilyMember.join(pet, member, Instant.now()));
  }

  private void agree() {
    agree.agree(new AgreeLocationConsentCommand(owner, 1));
  }

  private void assertVisible(long viewer, long diary, String place) throws Exception {
    mvc.perform(get(detailPath(diary)).with(auth(viewer))).andExpect(status().isOk())
        .andExpect(jsonPath("$.location.placeName").value(place))
        .andExpect(jsonPath("$.location.sourceAssetId").doesNotExist())
        .andExpect(jsonPath("$.location.consentRevision").doesNotExist());
  }

  private void assertHidden(long viewer, long diary) throws Exception {
    mvc.perform(get(detailPath(diary)).with(auth(viewer))).andExpect(status().isOk())
        .andExpect(jsonPath("$.content").value("일기 내용"))
        .andExpect(jsonPath("$.location").isEmpty());
  }

  private void assertCannotRead(long viewer, long diary) throws Exception {
    mvc.perform(get(detailPath(diary)).with(auth(viewer))).andExpect(status().isForbidden());
    mvc.perform(get(pinPath()).with(auth(viewer))).andExpect(status().isForbidden());
  }

  private void assertPinIds(long viewer, long... ids) throws Exception {
    var result = mvc.perform(get(pinPath()).with(auth(viewer))).andExpect(status().isOk())
        .andExpect(jsonPath("$.pins.length()").value(ids.length));
    if (ids.length > 0) {
      var values = java.util.Arrays.stream(ids).mapToObj(Math::toIntExact).toList();
      result.andExpect(jsonPath("$.pins[*].diaryId", containsInAnyOrder(values.toArray(Integer[]::new))));
    }
  }

  private String detailPath(long diary) {
    return "/api/v1/diaries/" + diary + "?petId=" + pet;
  }

  private String pinPath() {
    return "/api/v1/maps/pins?petId=" + pet
        + "&minLatitude=30&maxLatitude=40&minLongitude=120&maxLongitude=130";
  }

  private static JwtRequestPostProcessor auth(long member) {
    return jwt().jwt(token -> token.subject(Long.toString(member)));
  }
}
