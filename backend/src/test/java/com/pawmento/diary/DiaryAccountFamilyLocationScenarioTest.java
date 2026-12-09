package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryLocationChange;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.family.application.port.in.LeaveFamilyCommand;
import com.pawmento.family.application.port.in.LeaveFamilyUseCase;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.member.application.port.in.AgreeLocationConsentCommand;
import com.pawmento.member.application.port.in.AgreeLocationConsentUseCase;
import com.pawmento.member.application.port.in.RevokeLocationConsentUseCase;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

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
  @DisplayName("#1049-S3 현재 접근 권한이 있는 가족은 합류 전 위치와 핀을 보고, 다른 반려동물의 가족과 탈퇴한 가족은 보지 못한다")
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
    long shared = diary("예전에 공유한 길");
    long unshared = diary("공유하지 않았던 길");
    long unverified = diary("이력이 없는 예전 장소");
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
    long diary = diary("철회 전 장소");
    long viewer = member();
    join(viewer);
    agree();
    assertVisible(viewer, diary, "철회 전 장소");
    assertPinIds(viewer, diary);
    assertThat(jdbc.queryForObject("""
        select count(*) from location_usage_records
        where member_id=? and purpose='FAMILY_VIEW' and recipient='FAMILY'
        """, Long.class, owner)).isPositive();

    revoke.revoke(owner);
    assertHidden(viewer, diary);
    assertPinIds(viewer);
    agree();
    jdbc.update("update diary_location set created_at = now() where diary_id = ?", diary);
    long newDiary = diary("재동의 뒤 장소");
    assertHidden(viewer, diary);
    assertVisible(viewer, newDiary, "재동의 뒤 장소");
    assertPinIds(viewer, newDiary);
  }

  private long diary(String place) {
    return diaries.create(new CreateDiaryEntryCommand(owner, pet, "일기 내용", date,
        new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.5, place)), "제목")).diaryId();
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
