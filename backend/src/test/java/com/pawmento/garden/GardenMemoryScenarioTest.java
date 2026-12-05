package com.pawmento.garden;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.pawmento.diary.application.port.in.CreateDiaryEntryCommand;
import com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase;
import com.pawmento.diary.application.port.in.DiaryWriteFeatures;
import com.pawmento.family.application.port.in.LeaveFamilyCommand;
import com.pawmento.family.application.port.in.LeaveFamilyUseCase;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.garden.application.port.out.PickRandomIndexPort;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.ChangePetModeCommand;
import com.pawmento.pet.application.port.in.ChangePetModeUseCase;
import com.pawmento.question.application.port.in.CreateQuestionAnswerCommand;
import com.pawmento.question.application.port.in.CreateQuestionAnswerUseCase;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptCommand;
import com.pawmento.question.application.port.in.EnsureCurrentQuestionPromptUseCase;
import com.pawmento.support.PawmentoSpringTest;
import com.pawmento.support.PetRegistrationPhotos;
import com.pawmento.support.SignUpTokens;
import com.pawmento.support.TestClock;
import java.time.Instant;
import java.time.LocalDate;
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

// 시나리오는 docs/garden/home-data.md(#692-S6~S8)에 있다. 이슈 #720. 정원 무작위 기억 API를 요청으로 확인한다.
// 후보 순서는 다이어리(id 오름차순) 다음 질문 답변(id 오름차순)이고, 무작위 순번은 공통 spy PickRandomIndexPort로 고정한다
@PawmentoSpringTest
@AutoConfigureMockMvc
class GardenMemoryScenarioTest {
  // 한국 시각 2026-12-05 12:00
  static final Instant NOW = Instant.parse("2026-12-05T03:00:00Z");

  @Autowired MockMvc mvc;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired PetRegistrationPhotos pets;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired LeaveFamilyUseCase leave;
  @Autowired ChangePetModeUseCase modes;
  @Autowired SaveMediaAssetPort assets;
  @Autowired CreateDiaryEntryUseCase diaries;
  @Autowired EnsureCurrentQuestionPromptUseCase prompts;
  @Autowired CreateQuestionAnswerUseCase answers;
  @Autowired PickRandomIndexPort random;
  @Autowired TestClock clock;
  final JsonMapper json = JsonMapper.builder().build();

  @BeforeEach
  void fixClock() {
    clock.setInstant(NOW);
  }

  long member(String name) {
    return members
        .signUp(tokens.command(UUID.randomUUID() + "@garden.test", "Password123!", name))
        .id();
  }

  // 검증을 마친 다이어리 첨부를 만든다. 이미지는 썸네일이 있다
  long asset(long owner, long pet, boolean audio) {
    return asset(owner, pet, audio, "DIARY_ATTACHMENT");
  }

  long asset(long owner, long pet, boolean audio, String purpose) {
    var now = clock.instant().minusSeconds(60);
    var asset =
        MediaAsset.create(
            owner,
            pet,
            purpose,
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

  long diary(long author, long pet, String date, String content, Long... attachments) {
    return diaries
        .create(
            new CreateDiaryEntryCommand(
                author,
                pet,
                content,
                LocalDate.parse(date),
                new DiaryWriteFeatures(List.of(attachments), false),
                "기록 " + date))
        .diaryId();
  }

  // 아이의 모드를 바꾸고 그 모드의 현재 질문에 답한다
  long answer(long owner, long author, long pet, String mode, String content, Long... attachments) {
    modes.changeMode(new ChangePetModeCommand(owner, pet, mode));
    long prompt =
        prompts.ensure(new EnsureCurrentQuestionPromptCommand(author, pet)).current().prompt().promptId();
    return answers
        .create(new CreateQuestionAnswerCommand(author, pet, prompt, content, List.of(attachments)))
        .answer()
        .answerId();
  }

  MockHttpServletResponse call(long member, String query) throws Exception {
    return mvc.perform(
            get("/api/v1/garden/memories/random?" + query)
                .with(jwt().jwt(j -> j.subject("" + member))))
        .andReturn()
        .getResponse();
  }

  JsonNode ok(long member, String query) throws Exception {
    var response = call(member, query);
    assertThat(response.getStatus()).as("status for %s", query).isEqualTo(200);
    return json.readTree(response.getContentAsString());
  }

  @Test
  @DisplayName("#692-S6 가족 회원은 다이어리와 모든 모드의 질문 답변 중 고정한 순번의 기억을 필드 규칙대로 받고, 위치는 받지 않는다")
  void familyReadsRandomMemory() throws Exception {
    long owner = member("보리 엄마");
    long guardian = member("보리 언니");
    long pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    family.save(PetFamilyMember.join(pet, guardian, NOW));
    diary(owner, pet, "2026-11-01", "짧은 기록");
    long photo = asset(owner, pet, false);
    String longText = "가".repeat(130);
    long withMedia =
        diary(owner, pet, "2026-11-20", longText, asset(owner, pet, true), photo);
    answer(owner, owner, pet, "ACTIVE", "공을 좋아해요");
    long answerPhoto = asset(guardian, pet, false, "QUESTION_ANSWER_ATTACHMENT");
    long gardenAnswer = answer(owner, guardian, pet, "GARDEN", "산책길이 그리워요", answerPhoto);

    doReturn(1).when(random).pick(4);
    var diary = ok(guardian, "petId=" + pet);
    assertThat(diary.get("candidates").asInt()).isEqualTo(4);
    var memory = diary.get("memory");
    assertThat(memory.get("type").asString()).isEqualTo("DIARY");
    assertThat(memory.get("id").asLong()).isEqualTo(withMedia);
    assertThat(memory.get("mode").isNull()).isTrue();
    assertThat(memory.get("title").asString()).isEqualTo("기록 2026-11-20");
    assertThat(memory.get("excerpt").asString()).isEqualTo("가".repeat(120) + "…");
    assertThat(memory.get("authorName").asString()).isEqualTo("보리 엄마");
    assertThat(memory.get("date").asString()).isEqualTo("2026-11-20");
    assertThat(memory.get("thumbnailUrl").asString())
        .as("음성 다음의 첫 이미지")
        .isEqualTo("/api/v1/diaries/" + withMedia + "/attachments/" + photo + "/thumbnail?petId=" + pet);
    assertThat(memory.get("hasAudio").asBoolean()).isTrue();
    assertThat(diary.toString()).doesNotContain("latitude", "longitude", "placeName");

    doReturn(3).when(random).pick(4);
    var answer = ok(guardian, "petId=" + pet).get("memory");
    assertThat(answer.get("type").asString()).isEqualTo("QUESTION_ANSWER");
    assertThat(answer.get("id").asLong()).isEqualTo(gardenAnswer);
    assertThat(answer.get("mode").asString()).isEqualTo("GARDEN");
    assertThat(answer.get("title").asString()).isNotBlank();
    assertThat(answer.get("excerpt").asString()).isEqualTo("산책길이 그리워요");
    assertThat(answer.get("authorName").asString()).isEqualTo("보리 언니");
    assertThat(answer.get("date").asString()).isEqualTo("2026-12-05");
    // 손으로 이은 경로가 답변 상세의 첨부 썸네일 경로와 같은지 본다
    var detail =
        json.readTree(
            mvc.perform(
                    get("/api/v1/questions/answers/" + gardenAnswer + "?petId=" + pet)
                        .with(jwt().jwt(j -> j.subject("" + guardian))))
                .andReturn()
                .getResponse()
                .getContentAsString());
    assertThat(answer.get("thumbnailUrl").asString())
        .isEqualTo(detail.get("attachments").get(0).get("thumbnailUrl").asString())
        .isEqualTo(
            "/api/v1/questions/answers/"
                + gardenAnswer
                + "/attachments/"
                + answerPhoto
                + "/thumbnail?petId="
                + pet);
    assertThat(answer.get("hasAudio").asBoolean()).isFalse();
  }

  @Test
  @DisplayName("#692-S7 후보가 없으면 memory가 null이고, 1개면 제외를 무시하며, 2개 이상이면 방금 받은 기억을 빼고 고른다. 제외 값을 하나만 보내면 400이다")
  void emptySingleAndExcluded() throws Exception {
    long owner = member("두부 아빠");
    long empty = pets.createReadyPet(owner, "두부", "CAT", null).petId();
    long single = pets.createReadyPet(owner, "콩이", "DOG", null).petId();
    long two = pets.createReadyPet(owner, "나비", "CAT", null).petId();
    long only = diary(owner, single, "2026-11-01", "하나뿐인 기록");
    long first = diary(owner, two, "2026-11-01", "첫 기록");
    long second = diary(owner, two, "2026-11-02", "둘째 기록");

    var none = ok(owner, "petId=" + empty);
    assertThat(none.get("candidates").asInt()).isZero();
    assertThat(none.get("memory").isNull()).isTrue();

    var kept = ok(owner, "petId=" + single + "&excludeType=DIARY&excludeId=" + only);
    assertThat(kept.get("candidates").asInt()).isEqualTo(1);
    assertThat(kept.get("memory").get("id").asLong()).isEqualTo(only);

    // 제외한 뒤 남은 후보 1개에서 고른다
    doReturn(0).when(random).pick(1);
    var other = ok(owner, "petId=" + two + "&excludeType=DIARY&excludeId=" + first);
    assertThat(other.get("candidates").asInt()).as("제외 전 후보 수").isEqualTo(2);
    assertThat(other.get("memory").get("id").asLong()).isEqualTo(second);

    for (String half : List.of("excludeType=DIARY", "excludeId=" + first)) {
      var response = call(owner, "petId=" + two + "&" + half);
      assertThat(response.getStatus()).as("query=%s", half).isEqualTo(400);
      assertThat(response.getContentAsString()).as("query=%s", half).contains("VALIDATION");
    }
  }

  @Test
  @DisplayName("#692-S8 [권한] 가족이 아닌 회원과 가족에서 나간 회원은 다이어리 목록과 같은 거절이고, 다른 아이의 기록은 후보에 들어가지 않는다")
  void familyScopeOnly() throws Exception {
    long owner = member("소유 보호자");
    long stranger = member("지나가는 사람");
    long left = member("나간 가족");
    long pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    long otherPet = pets.createReadyPet(owner, "콩이", "DOG", null).petId();
    family.save(PetFamilyMember.join(pet, left, NOW));
    long mine = diary(owner, pet, "2026-11-01", "보리의 기록");
    diary(owner, otherPet, "2026-11-02", "콩이의 기록");
    leave.leave(new LeaveFamilyCommand(left, pet));

    var body = ok(owner, "petId=" + pet);
    assertThat(body.get("candidates").asInt()).isEqualTo(1);
    assertThat(body.get("memory").get("id").asLong()).isEqualTo(mine);

    for (long member : new long[] {stranger, left}) {
      int list =
          mvc.perform(
                  get("/api/v1/diaries?petId=" + pet)
                      .with(jwt().jwt(j -> j.subject("" + member))))
              .andReturn()
              .getResponse()
              .getStatus();
      var rejected = call(member, "petId=" + pet);
      assertThat(rejected.getStatus()).as("member=%s", member).isEqualTo(list).isEqualTo(403);
      assertThat(rejected.getContentAsString()).as("member=%s", member).doesNotContain("보리의 기록");
    }
  }
}
