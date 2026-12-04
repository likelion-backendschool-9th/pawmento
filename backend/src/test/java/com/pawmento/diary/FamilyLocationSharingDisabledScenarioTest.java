package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;

// 활성화 설정을 주지 않은 앱의 기본 배포 상태를 검증한다.
@SpringBootTest(properties = {
    "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
    "pawmento.media.worker.enabled=false"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class FamilyLocationSharingDisabledScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired tools.jackson.databind.json.JsonMapper json;
  @Autowired Environment environment;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired CreateDiaryEntryUseCase diaries;

  long member() {
    return members.signUp(tokens.command(UUID.randomUUID() + "@location.test", "Password123!", "가족")).id();
  }

  @Test
  @DisplayName("#448-S1 안내 전 기본 배포는 본인 위치·핀만 반환하고 가족 일기 열람은 유지한다 (고침 #453: 배포 활성화 분리)")
  void defaultDeploymentKeepsLocationsPrivate() throws Exception {
    assertThat(environment.getProperty("pawmento.location.family-sharing-enabled", Boolean.class)).isFalse();
    long owner = member(), writer = member();
    long pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    family.save(PetFamilyMember.join(pet, writer, Instant.now()));
    var written = new ArrayList<GetDiaryEntryResult>();
    for (long actor : new long[]{owner, writer}) {
      written.add(diaries.create(new CreateDiaryEntryCommand(actor, pet, "가족의 이야기",
          LocalDate.of(2026, 11, 17), new DiaryWriteFeatures(List.of(), DiaryLocationChange.manual(37.5, 127.0, "기억의 장소")), "함께한 길")));
    }
    String pins = "/api/v1/maps/pins?petId=" + pet + "&minLatitude=30&maxLatitude=40&minLongitude=120&maxLongitude=130";
    for (int i = 0; i < written.size(); i++) {
      var mine = written.get(i);
      var other = written.get(1 - i);
      var login = jwt().jwt(j -> j.subject("" + mine.createdBy()));
      mvc.perform(get("/api/v1/diaries/" + mine.diaryId() + "?petId=" + pet).with(login))
          .andExpect(status().isOk()).andExpect(jsonPath("$.location.latitude").value(37.5));
      mvc.perform(get("/api/v1/diaries/" + other.diaryId() + "?petId=" + pet).with(login))
          .andExpect(status().isOk()).andExpect(jsonPath("$.location").isEmpty());
      var page = json.readTree(mvc.perform(get("/api/v1/diaries?petId=" + pet + "&date=2026-11-17").with(login))
          .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2))
          .andReturn().getResponse().getContentAsString());
      boolean foundOther = false;
      for (var item : page.get("items")) {
        if (item.get("diaryId").asLong() == other.diaryId()) {
          foundOther = true;
          assertThat(item.get("location").isNull()).isTrue();
        }
      }
      assertThat(foundOther).isTrue();
      mvc.perform(get(pins).with(login)).andExpect(status().isOk())
          .andExpect(jsonPath("$.pins.length()").value(1))
          .andExpect(jsonPath("$.pins[0].diaryId").value(mine.diaryId()))
          .andExpect(jsonPath("$.truncated").value(false));
    }
  }
}
