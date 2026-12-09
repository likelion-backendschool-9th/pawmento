package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.diary.application.port.in.EditDiaryEntryCommand;
import com.pawmento.diary.application.port.in.EditDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.GetDiaryEntryResult;
import com.pawmento.diary.application.port.out.CheckDiaryAddressLookupPort;
import com.pawmento.diary.application.port.out.RequireDiaryLocationConsentPort;
import com.pawmento.map.application.port.out.RequireLocationConsentPort;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.map.application.port.out.LoadAddressPort;
import com.pawmento.media.adapter.out.persistence.MediaValidationJobJpaRepository;
import com.pawmento.media.adapter.out.storage.MediaStorageProperties;
import com.pawmento.media.application.port.in.CreateMediaUploadCommand;
import com.pawmento.media.application.port.in.CreateMediaUploadUseCase;
import com.pawmento.media.application.port.in.ProcessMediaWorkUseCase;
import com.pawmento.media.application.port.in.UploadMediaContentCommand;
import com.pawmento.media.application.port.in.UploadMediaContentUseCase;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.support.ExifFixtures;
import com.pawmento.member.application.exception.LocationConsentChangedException;
import com.pawmento.member.application.exception.LocationConsentRequiredException;
import com.pawmento.member.application.port.in.GetLocationConsentQuery;
import com.pawmento.member.application.port.in.GetLocationConsentUseCase;
import com.pawmento.member.application.port.in.ProcessLocationRevocationsUseCase;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentCommand;
import com.pawmento.member.application.port.in.RevokeAllLocationConsentResult;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.member.application.port.out.EraseRevokedDiaryLocationsPort;
import com.pawmento.member.application.port.out.EraseRevokedPhotoLocationsPort;
import com.pawmento.member.application.port.out.LocationErasureProgress;
import com.pawmento.support.LocationConsents;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.io.ByteArrayInputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.nio.file.Path;
import java.nio.ByteOrder;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

// 시나리오는 docs/diary/photo-location-auto.md(#678)에 있다. 이슈 #702(작업 순서 2, 백엔드 호환), #765(작업 순서 6, 정리)
// #597-S3은 docs/diary/location-consent-revocation.md에 있다. 이슈 #776(위치 쓰기·외부 전송의 동의 세대 재검사)
// #597-S2의 처리기 연결은 같은 문서에 있다. 이슈 #775(다이어리·사진 파기 어댑터)
// 동의 확인 스위치는 새 컨텍스트를 띄우지 않으려고 spy한 포트의 enabled()로 테스트 안에서만 켠다. 확인 자체는 member의 실제 포트가 한다
@PawmentoSpringTest
@AutoConfigureMockMvc
@TestPropertySource(properties = "pawmento.diary.candidate-address.enabled=true")
class DiaryPhotoMemberConsentScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired LocationConsents consents;
  @Autowired PetRegistrationPhotos pets;
  @Autowired CreateMediaUploadUseCase sessions;
  @Autowired UploadMediaContentUseCase uploads;
  @Autowired ProcessMediaWorkUseCase worker;
  @Autowired LoadMediaAssetPort assets;
  @Autowired MediaValidationJobJpaRepository jobs;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired EditDiaryEntryUseCase edits;
  @Autowired RevokeLocationConsentUseCase revoke;
  @Autowired GetLocationConsentUseCase locationConsent;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired ProcessLocationRevocationsUseCase revocations;
  @Autowired EraseRevokedDiaryLocationsPort diaryErasure;
  @Autowired EraseRevokedPhotoLocationsPort photoErasure;
  @Autowired MediaStorageProperties storage;
  @MockitoBean LoadAddressPort address;
  @MockitoSpyBean CheckDiaryAddressLookupPort lookup;
  @MockitoSpyBean RequireDiaryLocationConsentPort consentGate;
  @MockitoSpyBean RequireLocationConsentPort walkConsentGate;
  long owner, pet;

  @BeforeEach
  void setup() {
    jobs.deleteAll();
    owner = member();
    pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    when(address.loadByCoordinates(anyDouble(), anyDouble())).thenReturn(Optional.of("서울 중구 태평로1가"));
  }

  long member() {
    return members
        .signUp(tokens.command(UUID.randomUUID() + "@photo.test", "Password123!", "기록자"))
        .id();
  }

  // 사진별 동의를 보내지 않는 새 화면처럼 locationConsent를 null로 올린다
  MediaAsset upload(long actor, String purpose, Boolean consent, boolean gps) throws Exception {
    byte[] bytes =
        gps
            ? ExifFixtures.image("image/jpeg", ExifFixtures.tiff(37.5666, 126.9784, ByteOrder.LITTLE_ENDIAN))
            : getClass().getResourceAsStream("/media/sample.jpg").readAllBytes();
    long id =
        sessions
            .create(
                new CreateMediaUploadCommand(
                    actor, pet, purpose, "a.jpg", "image/jpeg", bytes.length, consent,
                    Boolean.TRUE.equals(consent) ? "diary-photo-location-v2" : null))
            .assetId();
    uploads.upload(new UploadMediaContentCommand(actor, pet, id, new ByteArrayInputStream(bytes)));
    assertThat(worker.processNext()).isTrue();
    return assets.findById(id).orElseThrow();
  }

  String candidates(long actor, long assetId) throws Exception {
    return mvc.perform(
            post("/api/v1/diaries/location-candidates?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + actor)))
                .contentType("application/json")
                .content("{\"attachmentIds\":[" + assetId + "]}"))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  String storedAddress(long assetId) {
    return jdbc.queryForObject(
        "select place_name from media_asset_location where asset_id = ?", String.class, assetId);
  }

  String detail(long actor, long diaryId) throws Exception {
    return mvc.perform(
            get("/api/v1/diaries/" + diaryId + "?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + actor))))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  Map<String, Object> location(long diaryId) {
    return jdbc.queryForMap(
        "select location_mode, location_latitude, location_place_name, title, content from diary_entries where id = ?",
        diaryId);
  }

  // 산책 하나와 좌표 2개를 DB에 직접 넣는다. ended가 false면 진행 중인 산책이다
  long walk(long petId, long memberId, boolean ended) {
    long walkId =
        jdbc.queryForObject(
            """
            insert into walks (pet_id, created_by, started_at, ended_at, last_activity_at, created_at, updated_at)
            values (?, ?, now() - interval '1 hour', %s, now(), now(), now()) returning id
            """
                .formatted(ended ? "now() - interval '30 minutes'" : "null"),
            Long.class, petId, memberId);
    jdbc.update(
        """
        insert into walk_points (walk_id, latitude, longitude, recorded_at)
        values (?, 37.5, 127.0, now() - interval '50 minutes'), (?, 37.6, 127.1, now() - interval '40 minutes')
        """,
        walkId, walkId);
    return walkId;
  }

  long walkCount(long walkId) {
    return jdbc.queryForObject("select count(*) from walks where id = ?", Long.class, walkId);
  }

  long points(long walkId) {
    return jdbc.queryForObject("select count(*) from walk_points where walk_id = ?", Long.class, walkId);
  }

  long pins(long diaryId) {
    return jdbc.queryForObject("select count(*) from diary_location where diary_id = ?", Long.class, diaryId);
  }

  long revision(long memberId) {
    return locationConsent.get(new GetLocationConsentQuery(memberId)).revision();
  }

  CreateDiaryEntryCommand manualWithoutName(long actor) {
    return new CreateDiaryEntryCommand(
        actor, pet, "산책", LocalDate.now(),
        new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, null)), "기억");
  }

  List<String> usages(long memberId) {
    return jdbc.queryForList(
        "select purpose || ',' || source || ',' || recipient from location_usage_records where member_id = ? order by id",
        String.class,
        memberId);
  }

  @Test
  @DisplayName("#678-S1 사진별 동의를 보내지 않으면 회원의 위치 동의로 다이어리 사진의 동의를 기록하고, 질문 사진에는 기록하지 않는다")
  void memberConsentDecidesDiaryPhoto() throws Exception {
    consents.agree(owner);

    var diaryPhoto = upload(owner, "DIARY_ATTACHMENT", null, true);
    var questionPhoto = upload(owner, "QUESTION_ANSWER_ATTACHMENT", null, false);

    assertThat(diaryPhoto.getStatus().name()).isEqualTo("READY");
    assertThat(diaryPhoto.getLocationConsent().granted()).isTrue();
    assertThat(diaryPhoto.getLocationConsent().policyVersion()).isEqualTo("member-location-v1");
    assertThat(jdbc.queryForObject(
            "select count(*) from media_asset_location where asset_id = ?", Long.class, diaryPhoto.getId()))
        .as("GPS 후보")
        .isEqualTo(1L);
    assertThat(questionPhoto.getLocationConsent().granted()).as("질문 사진").isFalse();

    // 정리 단계(#765): 업로드 요청의 사진별 동의 필드는 값과 관계없이 400이고 세션을 만들지 않는다
    Long before = jdbc.queryForObject("select count(*) from media_assets where pet_id = ?", Long.class, pet);
    for (String consent :
        List.of("{\"granted\":true,\"policyVersion\":\"diary-photo-location-v2\"}", "{\"granted\":false}", "true")) {
      int status =
          mvc.perform(
                  post("/api/v1/media/uploads?petId=" + pet)
                      .with(jwt().jwt(j -> j.subject("" + owner)))
                      .contentType("application/json")
                      .content(
                          "{\"purpose\":\"DIARY_ATTACHMENT\",\"filename\":\"a.jpg\",\"mimeType\":\"image/jpeg\","
                              + "\"sizeBytes\":10,\"locationConsent\":" + consent + "}"))
              .andReturn()
              .getResponse()
              .getStatus();
      assertThat(status).as("locationConsent=%s", consent).isEqualTo(400);
    }
    assertThat(jdbc.queryForObject("select count(*) from media_assets where pet_id = ?", Long.class, pet))
        .as("세션 없음")
        .isEqualTo(before);
  }

  @Test
  @DisplayName("#678-S1 위치 동의가 없는 회원의 다이어리 사진은 동의 없이 기록되고 GPS 원본은 LOCATION_METADATA_NOT_ALLOWED로 거부된다")
  void unconsentedMemberGpsIsRejected() throws Exception {
    var plain = upload(owner, "DIARY_ATTACHMENT", null, false);
    var gps = upload(owner, "DIARY_ATTACHMENT", null, true);

    assertThat(plain.getStatus().name()).isEqualTo("READY");
    assertThat(plain.getLocationConsent().granted()).isFalse();
    assertThat(gps.getStatus().name()).isEqualTo("REJECTED");
    assertThat(gps.getFailureReason()).isEqualTo("LOCATION_METADATA_NOT_ALLOWED");
  }

  @Test
  @DisplayName("#678-S2 동의 회원은 후보와 주소를 받고, 같은 사진을 다시 조회해도 네이버에 다시 보내지 않으며 확인자료는 보낸 한 번만 남는다")
  void candidateAddressIsLookedUpOnce() throws Exception {
    consents.agree(owner);
    var photo = upload(owner, "DIARY_ATTACHMENT", null, true);

    assertThat(candidates(owner, photo.getId())).contains("\"placeName\":\"서울 중구 태평로1가\"");
    assertThat(candidates(owner, photo.getId())).contains("\"placeName\":\"서울 중구 태평로1가\"");

    verify(address, times(1)).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(storedAddress(photo.getId())).isEqualTo("서울 중구 태평로1가");
    assertThat(usages(owner)).containsExactly("ADDRESS_LOOKUP,PHOTO,NAVER");

    // 지금 위치 동의가 없으면 보관한 주소도 돌려주지 않는다
    doReturn(false).when(lookup).consented(owner);
    assertThat(candidates(owner, photo.getId())).contains("\"placeName\":null");
  }

  @Test
  @DisplayName("#678-S2 [외부] 주소 조회 스위치가 꺼져 있거나 회원의 지금 위치 동의가 없으면 네이버에 보내지 않고 확인자료도 남기지 않는다")
  void noLookupWithoutSwitchOrConsent() throws Exception {
    // 옛 화면처럼 사진별 동의로 후보를 만든 회원. 회원 위치정보 동의는 하지 않았다
    var photo = upload(owner, "DIARY_ATTACHMENT", true, true);

    String withoutConsent = candidates(owner, photo.getId());
    doReturn(false).when(lookup).enabled();
    String switchedOff = candidates(owner, photo.getId());

    assertThat(withoutConsent).as("동의 없음").contains("\"placeName\":null").contains("\"latitude\":37.566");
    assertThat(switchedOff).as("스위치 꺼짐").doesNotContain("placeName").contains("\"latitude\":37.566");
    verify(address, never()).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(storedAddress(photo.getId())).isNull();
    assertThat(usages(owner)).isEmpty();
  }

  @Test
  @DisplayName("#678-S2 [외부] 주소 조회가 실패하면 placeName:null이고 보관하지 않아 다음 조회에서 다시 묻는다")
  void failedLookupIsRetried() throws Exception {
    consents.agree(owner);
    var photo = upload(owner, "DIARY_ATTACHMENT", null, true);
    when(address.loadByCoordinates(anyDouble(), anyDouble()))
        .thenReturn(Optional.empty())
        .thenReturn(Optional.of("서울 중구 태평로1가"));

    assertThat(candidates(owner, photo.getId())).contains("\"placeName\":null");
    assertThat(storedAddress(photo.getId())).isNull();
    assertThat(candidates(owner, photo.getId())).contains("\"placeName\":\"서울 중구 태평로1가\"");

    verify(address, times(2)).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(usages(owner)).as("하루 한 줄").containsExactly("ADDRESS_LOOKUP,PHOTO,NAVER");
  }

  @Test
  @DisplayName("#678-S3 AUTO 저장은 후보 조회 때 보관한 주소를 쓰고 네이버에 다시 묻지 않는다")
  void autoSaveUsesStoredAddress() throws Exception {
    consents.agree(owner);
    var photo = upload(owner, "DIARY_ATTACHMENT", null, true);
    candidates(owner, photo.getId());
    clearInvocations(address);

    var saved =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner, pet, "함께한 하루", LocalDate.now(),
                new DiaryWriteFeatures(List.of(photo.getId()), DiaryLocationChange.auto()), "기억"));

    verify(address, never()).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(jdbc.queryForObject(
            "select place_name from diary_location where diary_id = ?", String.class, saved.diaryId()))
        .isEqualTo("서울 중구 태평로1가");
  }

  @Test
  @DisplayName("#678-S2 동의 확인 스위치가 켜지면 미동의 회원의 후보 조회는 403이고 네이버에 보내지 않으며, 동의하면 후보와 주소를 받는다")
  void candidateRequiresMemberConsent() throws Exception {
    // 옛 화면에서 사진별로 동의해 후보가 있는 사진. 회원 위치정보 동의는 없다
    var photo = upload(owner, "DIARY_ATTACHMENT", true, true);
    doReturn(true).when(consentGate).enabled();

    var response =
        mvc.perform(
                post("/api/v1/diaries/location-candidates?petId=" + pet)
                    .with(jwt().jwt(j -> j.subject("" + owner)))
                    .contentType("application/json")
                    .content("{\"attachmentIds\":[" + photo.getId() + "]}"))
            .andReturn()
            .getResponse();
    assertThat(response.getStatus()).isEqualTo(403);
    assertThat(response.getContentAsString()).contains("LOCATION_CONSENT_REQUIRED").doesNotContain("latitude");
    verify(address, never()).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(usages(owner)).as("확인자료").isEmpty();

    consents.agree(owner);
    assertThat(candidates(owner, photo.getId())).contains("\"placeName\":\"서울 중구 태평로1가\"");
  }

  @Test
  @DisplayName("#678-S3 동의 확인 스위치가 켜지면 미동의 회원의 AUTO·MANUAL 저장과 저장된 AUTO의 첨부 변경은 403이고 일기와 네이버 요청이 없으며, NONE·위치 생략 저장은 된다")
  void savingLocationRequiresMemberConsent() throws Exception {
    consents.agree(owner);
    var photo = upload(owner, "DIARY_ATTACHMENT", null, true);
    var saved =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner, pet, "자동 위치", LocalDate.now(),
                new DiaryWriteFeatures(List.of(photo.getId()), DiaryLocationChange.auto()), "기억"));
    revoke.revoke(owner);
    doReturn(true).when(consentGate).enabled();
    clearInvocations(address);
    Long before = jdbc.queryForObject("select count(*) from diary_entries where pet_id = ?", Long.class, pet);

    var denied =
        List.of(
            new DiaryWriteFeatures(List.of(photo.getId()), DiaryLocationChange.auto()),
            new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, "공원")),
            // 장소 이름이 없어 저장 때 네이버로 확인하는 경로도 보내기 전에 막는다(#732)
            new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, null)));
    for (var features : denied)
      assertThatThrownBy(
              () ->
                  diaries.create(
                      new CreateDiaryEntryCommand(owner, pet, "본문", LocalDate.now(), features, "기억")))
          .as("location=%s", features.location().kind())
          .isInstanceOf(LocationConsentRequiredException.class);
    // 저장된 AUTO 일기의 첨부를 보내면 서버가 대표 위치를 다시 고르므로 막는다
    assertThatThrownBy(
            () ->
                edits.edit(
                    new EditDiaryEntryCommand(
                        owner, pet, saved.diaryId(), "본문", null, saved.version(),
                        new DiaryWriteFeatures(List.of(), DiaryLocationChange.keep()))))
        .as("저장된 AUTO의 첨부 변경")
        .isInstanceOf(LocationConsentRequiredException.class);
    verify(address, never()).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(jdbc.queryForObject("select count(*) from diary_entries where pet_id = ?", Long.class, pet))
        .as("일기 없음")
        .isEqualTo(before);

    // 위치 없이 저장하거나, 저장된 AUTO 일기의 본문만 바꾸는 것은 동의 없이 된다
    diaries.create(
        new CreateDiaryEntryCommand(
            owner, pet, "위치 없음", LocalDate.now(),
            new DiaryWriteFeatures(List.of(), DiaryLocationChange.none()), "기억"));
    diaries.create(new CreateDiaryEntryCommand(owner, pet, "위치 생략", LocalDate.now(), "기억"));
    var textOnly =
        edits.edit(
            new EditDiaryEntryCommand(owner, pet, saved.diaryId(), "본문만", null, saved.version()));
    assertThat(textOnly.location().mode()).as("저장된 위치 유지").isEqualTo("AUTO");
  }

  @Test
  @DisplayName("#597-S3 처음 읽은 동의 세대가 바뀌었거나 전체 철회가 수락되면 다이어리 위치 저장·네이버 전송·사진 위치 동의 기록을 하지 않고, 파기 전(PROCESSING)에도 철회한 회원의 위치를 보여 주지 않는다")
  void revokedGenerationIsNotWrittenOrShown() throws Exception {
    consents.agree(owner);
    doReturn(true).when(consentGate).enabled();
    var photo = upload(owner, "DIARY_ATTACHMENT", null, true);
    var saved =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner, pet, "산책", LocalDate.now(),
                new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, "한강공원")), "기억"));
    assertThat(detail(owner, saved.diaryId())).contains("\"placeName\":\"한강공원\"");
    long revision = revision(owner);
    Long before = jdbc.queryForObject("select count(*) from diary_entries where pet_id = ?", Long.class, pet);
    clearInvocations(address);

    // 게이트 안에서 처음 읽은 세대가 보내기·저장 직전 세대와 다르면(중간에 철회·재동의) 409이고 네이버 요청이 없다
    doReturn(revision - 1).when(consentGate).revision(owner);
    assertThatThrownBy(() -> diaries.create(manualWithoutName(owner)))
        .isInstanceOf(LocationConsentChangedException.class);
    doCallRealMethod().when(consentGate).revision(owner);

    assertThat(
            revoke.revokeAll(new RevokeAllLocationConsentCommand(owner, UUID.randomUUID(), revision)).outcome())
        .isEqualTo(RevokeAllLocationConsentResult.Outcome.ACCEPTED);
    assertThat(jdbc.queryForObject(
            "select status from location_revocation where member_id = ?", String.class, owner))
        .isEqualTo("PROCESSING");
    assertThat(detail(owner, saved.diaryId())).as("파기 전에도 위치 없음").doesNotContain("latitude", "한강공원");

    assertThatThrownBy(() -> diaries.create(manualWithoutName(owner)))
        .as("철회 뒤 고른 위치 저장")
        .isInstanceOf(LocationConsentRequiredException.class);
    int candidate =
        mvc.perform(
                post("/api/v1/diaries/location-candidates?petId=" + pet)
                    .with(jwt().jwt(j -> j.subject("" + owner)))
                    .contentType("application/json")
                    .content("{\"attachmentIds\":[" + photo.getId() + "]}"))
            .andReturn()
            .getResponse()
            .getStatus();
    assertThat(candidate).as("철회 뒤 후보 조회").isEqualTo(403);
    assertThat(upload(owner, "DIARY_ATTACHMENT", null, false).getLocationConsent().granted())
        .as("철회 뒤 올린 사진의 위치 동의")
        .isFalse();
    verify(address, never()).loadByCoordinates(anyDouble(), anyDouble());
    assertThat(jdbc.queryForObject("select count(*) from diary_entries where pet_id = ?", Long.class, pet))
        .as("일기 없음")
        .isEqualTo(before);
  }

  @Test
  @DisplayName("#597-S3 [동시성] 다이어리 저장이 네이버 주소를 기다리며 회원 위치 게이트를 쥐고 있으면 전체 철회는 기다렸다가 저장이 끝난 뒤 수락되고, 먼저 저장된 위치는 철회 뒤 보이지 않는다")
  void revokeAllWaitsForDiaryAddressLookup() throws Exception {
    consents.agree(owner);
    doReturn(true).when(consentGate).enabled();
    long revision = revision(owner);
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    when(address.loadByCoordinates(anyDouble(), anyDouble()))
        .thenAnswer(
            invocation -> {
              entered.countDown();
              release.await(5, TimeUnit.SECONDS);
              return Optional.of("서울 중구 태평로1가");
            });
    var executor = Executors.newFixedThreadPool(2);
    try {
      Future<GetDiaryEntryResult> saving = executor.submit(() -> diaries.create(manualWithoutName(owner)));
      assertThat(entered.await(5, TimeUnit.SECONDS)).as("네이버 요청 시작").isTrue();

      Future<RevokeAllLocationConsentResult> revoking =
          executor.submit(
              () -> revoke.revokeAll(new RevokeAllLocationConsentCommand(owner, UUID.randomUUID(), revision)));
      await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(3)).until(() -> !revoking.isDone());

      release.countDown();
      var saved = saving.get(10, TimeUnit.SECONDS);
      assertThat(saved.location().placeName()).as("먼저 게이트에 든 저장").isEqualTo("서울 중구 태평로1가");
      assertThat(revoking.get(10, TimeUnit.SECONDS).outcome())
          .isEqualTo(RevokeAllLocationConsentResult.Outcome.ACCEPTED);
      assertThat(detail(owner, saved.diaryId())).as("철회 뒤").doesNotContain("latitude", "태평로");
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }

  @Test
  @DisplayName("#597-S2 전체 철회 처리기는 철회한 회원이 여러 반려동물에 쓴 AUTO·MANUAL 위치·핀과 그가 올린 사진의 후보·동의·원본, 그가 한 산책과 좌표를 지우고, 사진·본문과 다른 가족의 위치·산책은 남긴 뒤 작업을 완료한다 (#775)")
  void revocationProcessorErasesDiaryAndPhotoLocations() throws Exception {
    consents.agree(owner);
    long guardian = member();
    consents.agree(guardian);
    family.save(PetFamilyMember.join(pet, guardian, Instant.now()));
    long other = pets.createReadyPet(owner, "콩이", "CAT", null).petId();
    var photo = upload(owner, "DIARY_ATTACHMENT", null, true);
    var auto =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner, pet, "자동 위치", LocalDate.now(),
                new DiaryWriteFeatures(List.of(photo.getId()), DiaryLocationChange.auto()), "사진 기억"));
    var manual =
        diaries.create(
            new CreateDiaryEntryCommand(
                owner, other, "고른 위치", LocalDate.now(),
                new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, "한강공원")), "산책"));
    var theirs =
        diaries.create(
            new CreateDiaryEntryCommand(
                guardian, pet, "가족 기록", LocalDate.now(),
                new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.6, 127.1, "놀이터")), "놀이"));
    assertThat(pins(auto.diaryId()) + pins(manual.diaryId())).as("철회 전 핀").isEqualTo(2);
    // 철회자가 다른 반려동물과 진행 중인 산책, 가족 반려동물과 끝낸 산책, 같은 반려동물과 가족이 한 산책. 산책 저장을 막는
    // 동의 확인 스위치가 켜져 있어야 산책 담당이 끝난다 (#775 리뷰)
    doReturn(true).when(walkConsentGate).enabled();
    long ownerWalk = walk(pet, owner, true);
    long ownerOpenWalk = walk(other, owner, false);
    long guardianWalk = walk(pet, guardian, true);
    // 일반 미디어 작업자가 이미 지운 업로드 원본을 되살려, 이번 처리기가 원본을 지우는지 본다. 검증 중 끊겨 남은
    // 작업 폴더(GPS가 든 복사본)도 하나 만든다
    Path original = storage.root().resolve("tmp/uploads").resolve(photo.getTemporaryStorageKey() + ".upload");
    Files.write(original, new byte[] {1, 2, 3});
    jdbc.update("update media_assets set temporary_file_deleted = false where id = ?", photo.getId());
    Path workspace = storage.root().resolve("tmp/work").resolve("decode-" + photo.getId() + "-left");
    Files.createDirectory(workspace);
    Files.write(workspace.resolve("input"), new byte[] {4, 5, 6});
    Path service = storage.root().resolve("files").resolve(photo.getVerified().storageKey() + ".media");
    assertThat(service).as("서비스본").exists();

    revoke.revokeAll(new RevokeAllLocationConsentCommand(owner, UUID.randomUUID(), revision(owner)));
    revocations.processPending();

    for (long diaryId : List.of(auto.diaryId(), manual.diaryId())) {
      assertThat(location(diaryId).get("location_mode")).as("diary=%s", diaryId).isEqualTo("NONE");
      assertThat(location(diaryId).get("location_latitude")).as("diary=%s", diaryId).isNull();
      assertThat(location(diaryId).get("location_place_name")).as("diary=%s", diaryId).isNull();
      assertThat(pins(diaryId)).as("diary=%s 핀", diaryId).isZero();
    }
    assertThat(location(auto.diaryId())).containsEntry("title", "사진 기억").containsEntry("content", "자동 위치");
    assertThat(jdbc.queryForObject(
            "select count(*) from diary_attachments where diary_id = ?", Long.class, auto.diaryId()))
        .as("첨부 참조")
        .isEqualTo(1L);
    assertThat(location(theirs.diaryId())).containsEntry("location_mode", "MANUAL").containsEntry("location_place_name", "놀이터");
    assertThat(pins(theirs.diaryId())).as("다른 가족의 핀").isEqualTo(1L);

    var erased = assets.findById(photo.getId()).orElseThrow();
    assertThat(erased.getStatus().name()).isEqualTo("READY");
    assertThat(erased.getLocationConsent().granted()).as("사진 위치 동의").isFalse();
    assertThat(erased.isTemporaryFileDeleted()).as("업로드 원본").isTrue();
    assertThat(original).as("업로드 원본 파일").doesNotExist();
    assertThat(workspace).as("남은 검증 작업 폴더").doesNotExist();
    assertThat(service).as("서비스본은 남음").exists();
    assertThat(jdbc.queryForObject(
            "select count(*) from media_asset_location where asset_id = ?", Long.class, photo.getId()))
        .as("GPS 후보")
        .isZero();

    assertThat(walkCount(ownerWalk) + walkCount(ownerOpenWalk)).as("철회자의 산책").isZero();
    assertThat(points(ownerWalk) + points(ownerOpenWalk)).as("철회자의 좌표").isZero();
    assertThat(walkCount(guardianWalk)).as("다른 가족의 산책").isEqualTo(1L);
    assertThat(points(guardianWalk)).as("다른 가족의 좌표").isEqualTo(2L);
    // 다시 불러도 결과가 같고 두 담당 모두 끝났다. 산책·확인자료도 끝나 처리기가 작업을 완료했다 (#775)
    assertThat(diaryErasure.eraseWrittenBy(owner, () -> true)).isEqualTo(LocationErasureProgress.DONE);
    assertThat(photoErasure.eraseUploadedBy(owner, photo.getId(), () -> true)).isEqualTo(LocationErasureProgress.DONE);
    // 작업이 이미 끝났다고 보면(다른 처리기가 먼저 완료) 더 지우지 않고 멈춘다. 그사이 저장된 위치는 남는다
    assertThat(diaryErasure.eraseWrittenBy(guardian, () -> false)).isEqualTo(LocationErasureProgress.PENDING);
    assertThat(location(theirs.diaryId())).containsEntry("location_mode", "MANUAL").containsEntry("location_place_name", "놀이터");
    assertThat(jdbc.queryForObject(
            "select status from location_revocation where member_id = ?", String.class, owner))
        .isEqualTo("COMPLETED");
  }

  @Test
  @DisplayName("#597-S4 [장애] 사진 하나의 업로드 원본을 정리하지 못해도 다음 사진은 처리하고 PENDING으로 남긴 뒤, 잠금이 풀리면 다음 실행에서 끝낸다")
  void photoCleanupFailureDoesNotStopLaterPhotos() throws Exception {
    consents.agree(owner);
    var first = upload(owner, "DIARY_ATTACHMENT", null, true);
    var second = upload(owner, "DIARY_ATTACHMENT", null, true);
    Path locked = restoreOriginal(first);
    Path next = restoreOriginal(second);
    revoke.revokeAll(new RevokeAllLocationConsentCommand(owner, UUID.randomUUID(), revision(owner)));

    try (var channel = FileChannel.open(locked, StandardOpenOption.WRITE); var ignored = channel.lock()) {
      assertThat(photoErasure.eraseUploadedBy(owner, second.getId(), () -> true))
          .as("첫 사진 원본이 잠겨 있을 때")
          .isEqualTo(LocationErasureProgress.PENDING);
      assertThat(locked).as("잠긴 첫 사진 원본").exists();
      assertThat(next).as("뒤 사진 원본").doesNotExist();
      assertThat(assets.findById(second.getId()).orElseThrow().getLocationConsent().granted())
          .as("뒤 사진 위치 동의")
          .isFalse();
    }
    assertThat(photoErasure.eraseUploadedBy(owner, second.getId(), () -> true)).isEqualTo(LocationErasureProgress.DONE);
    assertThat(locked).as("잠금이 풀린 뒤 첫 사진 원본").doesNotExist();
  }

  // 일반 미디어 작업자가 이미 지운 업로드 원본을 되살린다. 철회 처리기가 원본을 지우는지 보기 위해서다
  Path restoreOriginal(MediaAsset asset) throws Exception {
    Path original = storage.root().resolve("tmp/uploads").resolve(asset.getTemporaryStorageKey() + ".upload");
    Files.write(original, new byte[] {1, 2, 3});
    jdbc.update("update media_assets set temporary_file_deleted = false where id = ?", asset.getId());
    return original;
  }
}
