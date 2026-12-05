package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.diary.application.port.out.CheckDiaryAddressLookupPort;
import com.pawmento.map.application.port.out.LoadAddressPort;
import com.pawmento.media.adapter.out.persistence.MediaValidationJobJpaRepository;
import com.pawmento.media.application.port.in.CreateMediaUploadCommand;
import com.pawmento.media.application.port.in.CreateMediaUploadUseCase;
import com.pawmento.media.application.port.in.ProcessMediaWorkUseCase;
import com.pawmento.media.application.port.in.UploadMediaContentCommand;
import com.pawmento.media.application.port.in.UploadMediaContentUseCase;
import com.pawmento.media.application.port.out.LoadMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.support.ExifFixtures;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.LocationConsents;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.io.ByteArrayInputStream;
import java.nio.ByteOrder;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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

// 시나리오는 docs/diary/photo-location-auto.md(#678)에 있다. 이슈 #702(작업 순서 2, 백엔드 호환)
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
  @MockitoBean LoadAddressPort address;
  @MockitoSpyBean CheckDiaryAddressLookupPort lookup;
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
}
