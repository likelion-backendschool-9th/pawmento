package com.pawmento.diary;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// 시나리오는 docs/garden/home-data.md(#692-S1~S3)에 있다. 이슈 #719. 다이어리 요약 API를 요청으로 확인한다.
@PawmentoSpringTest
@AutoConfigureMockMvc
class DiarySummaryScenarioTest {
  // 한국 시각 2026-12-05 12:00
  static final Instant NOW = Instant.parse("2026-12-05T03:00:00Z");

  @Autowired MockMvc mvc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired SaveMediaAssetPort assets;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired TestClock clock;
  final JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void fixClock() {
    clock.setInstant(NOW);
  }

  long member(String name) {
    return members
        .signUp(tokens.command(UUID.randomUUID() + "@summary.test", "Password123!", name))
        .id();
  }

  // 검증을 마친 다이어리 첨부를 만든다. 이미지는 썸네일이 있다
  long asset(long owner, long pet, boolean audio) {
    var now = clock.instant().minusSeconds(60);
    var asset =
        MediaAsset.create(
            owner,
            pet,
            "DIARY_ATTACHMENT",
            "file",
            audio ? "audio/webm" : "image/png",
            10,
            UUID.randomUUID().toString(),
            now);
    asset.begin(now);
    asset.received(new StoredUpload(10, "a".repeat(64)), now);
    asset.validated(
        new VerifiedMedia(
            UUID.randomUUID().toString(),
            audio ? "audio/mp4" : "image/png",
            10,
            "a".repeat(64),
            audio ? 1000L : null,
            audio ? null : 1,
            audio ? null : 1,
            audio ? null : 5L),
        now);
    return assets.save(asset).getId();
  }

  long diary(long author, long pet, String date, Long... attachments) {
    return diaries
        .create(
            new CreateDiaryEntryCommand(
                author,
                pet,
                "본문 " + date,
                LocalDate.parse(date),
                new DiaryWriteFeatures(List.of(attachments), false),
                "기록 " + date))
        .diaryId();
  }

  MockHttpServletResponse summary(long member, long pet) throws Exception {
    return mvc.perform(
            get("/api/v1/diaries/summary?petId=" + pet)
                .with(jwt().jwt(j -> j.subject("" + member))))
        .andReturn()
        .getResponse();
  }

  JsonNode ok(long member, long pet) throws Exception {
    var response = summary(member, pet);
    assertThat(response.getStatus()).isEqualTo(200);
    return json.readTree(response.getContentAsString());
  }

  static List<String> field(JsonNode items, String name) {
    var values = new ArrayList<String>();
    items.forEach(item -> values.add(item.get(name).isNull() ? null : item.get(name).asString()));
    return values;
  }

  String thumbnail(long pet, long diary, long asset) {
    return "/api/v1/diaries/" + diary + "/attachments/" + asset + "/thumbnail?petId=" + pet;
  }

  @Test
  @DisplayName("#692-S1 가족 회원은 오늘 날짜, 다이어리 건수, 사진 있는 최근 기록 3개, 같은 월·일의 지난 기록을 받고 위치·본문은 받지 않는다")
  void familyReadsSummary() throws Exception {
    long owner = member("보리 엄마");
    long guardian = member("보리 언니");
    long pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    family.save(PetFamilyMember.join(pet, guardian, NOW));

    long voice = asset(owner, pet, true);
    long first = asset(owner, pet, false);
    long dec1 = diary(owner, pet, "2026-12-01", voice, first, asset(owner, pet, false));
    long nov20 = asset(owner, pet, false);
    long nov20Diary = diary(owner, pet, "2026-11-20", nov20);
    long lastYear = asset(owner, pet, false);
    long lastYearDiary = diary(owner, pet, "2025-12-05", lastYear);
    long twoYears = diary(owner, pet, "2024-12-05", asset(owner, pet, true));
    long dec3 = asset(guardian, pet, false);
    long dec3Diary = diary(guardian, pet, "2026-12-03", dec3);
    diary(guardian, pet, "2026-10-01");

    var body = ok(guardian, pet);

    assertThat(body.get("today").asString()).isEqualTo("2026-12-05");
    assertThat(body.get("count").asLong()).isEqualTo(6);
    assertThat(field(body.get("photos"), "recordedDate"))
        .as("사진 있는 2025-12-05는 넷째라 빠진다")
        .containsExactly("2026-12-03", "2026-12-01", "2026-11-20");
    assertThat(field(body.get("photos"), "thumbnailUrl"))
        .as("음성 다음의 첫 이미지")
        .containsExactly(
            thumbnail(pet, dec3Diary, dec3),
            thumbnail(pet, dec1, first),
            thumbnail(pet, nov20Diary, nov20));
    assertThat(body.get("photos").get(1).get("title").asString()).isEqualTo("기록 2026-12-01");
    assertThat(field(body.get("onThisDay"), "diaryId"))
        .containsExactly("" + lastYearDiary, "" + twoYears);
    assertThat(field(body.get("onThisDay"), "yearsAgo")).containsExactly("1", "2");
    assertThat(field(body.get("onThisDay"), "thumbnailUrl"))
        .as("음성만 있으면 null")
        .containsExactly(thumbnail(pet, lastYearDiary, lastYear), null);
    assertThat(body.toString())
        .doesNotContain("latitude", "longitude", "placeName", "content", "본문");
  }

  @Test
  @DisplayName("#692-S1 [경계] 최신 첨부 기록 20개가 음성뿐이면 다음 묶음에서 계속 찾아, 같은 날짜로 묶음 경계에 걸린 사진 기록도 빠뜨리지 않는다")
  void photosContinueToNextBatch() throws Exception {
    long owner = member("묶음 보호자");
    long pet = pets.createReadyPet(owner, "묶음", "DOG", null).petId();
    // 같은 날짜에서는 id가 작을수록 뒤라, 가장 먼저 만든 사진 기록이 두 번째 묶음에 들어간다
    long sameDay = asset(owner, pet, false);
    long sameDayDiary = diary(owner, pet, "2026-11-01", sameDay);
    long older = asset(owner, pet, false);
    long olderDiary = diary(owner, pet, "2026-10-01", older);
    for (int i = 0; i < 21; i++) diary(owner, pet, "2026-11-01", asset(owner, pet, true));

    assertThat(field(ok(owner, pet).get("photos"), "thumbnailUrl"))
        .containsExactly(thumbnail(pet, sameDayDiary, sameDay), thumbnail(pet, olderDiary, older));
  }

  @Test
  @DisplayName("#692-S2 기록이 없으면 0건과 빈 목록이고, 가족이 아닌 회원은 다이어리 목록과 같은 거절을 받아 건수·제목을 보지 못한다")
  void emptyAndRejected() throws Exception {
    long owner = member("두부 아빠");
    long stranger = member("지나가는 사람");
    long empty = pets.createReadyPet(owner, "두부", "CAT", null).petId();
    long other = pets.createReadyPet(owner, "콩이", "DOG", null).petId();
    diary(owner, other, "2026-12-01");

    var body = ok(owner, empty);
    assertThat(body.get("count").asLong()).isZero();
    assertThat(body.get("photos").isEmpty()).isTrue();
    assertThat(body.get("onThisDay").isEmpty()).isTrue();

    var list =
        mvc.perform(
                get("/api/v1/diaries?petId=" + other)
                    .with(jwt().jwt(j -> j.subject("" + stranger))))
            .andReturn()
            .getResponse();
    var rejected = summary(stranger, other);
    assertThat(rejected.getStatus()).isEqualTo(list.getStatus()).isEqualTo(403);
    assertThat(rejected.getContentAsString()).doesNotContain("count", "기록 2026-12-01");
  }

  @Test
  @DisplayName("#692-S3 [경계] 오늘은 한국 날짜로 정하고, 2월 29일 기록은 월·일이 같은 날에만 지난 오늘에 나온다")
  void koreanDateAndLeapDay() throws Exception {
    long owner = member("자정 보호자");
    long pet = pets.createReadyPet(owner, "자정", "DOG", null).petId();
    long midnight = diary(owner, pet, "2025-12-05");
    diary(owner, pet, "2025-12-04");
    diary(owner, pet, "2024-02-29");
    long feb28 = diary(owner, pet, "2025-02-28");

    // UTC로는 12-04이지만 한국은 12-05 00:00이다
    clock.setInstant(Instant.parse("2026-12-04T15:00:00Z"));
    var body = ok(owner, pet);
    assertThat(body.get("today").asString()).isEqualTo("2026-12-05");
    assertThat(field(body.get("onThisDay"), "diaryId")).containsExactly("" + midnight);

    clock.setInstant(Instant.parse("2026-02-28T03:00:00Z"));
    assertThat(field(ok(owner, pet).get("onThisDay"), "diaryId"))
        .as("2024-02-29는 2026-02-28에 나오지 않는다")
        .containsExactly("" + feb28);
  }
}
