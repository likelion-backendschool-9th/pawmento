package com.pawmento.postcard;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.global.security.JwtClaims;
import com.pawmento.postcard.application.port.in.RequestPostcardCommand;
import com.pawmento.postcard.domain.PostcardConsentPolicy;
import com.pawmento.postcard.domain.PostcardPolicy;
import com.pawmento.postcard.domain.exception.PostcardConsentRequiredException;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

class PostcardScenarioTest extends QuestionAnswerPostcardScenarioSupport {
  @Autowired SavePetFamilyMemberPort families;

  @Test
  @DisplayName("#103-S1 정원 모드 일기로 엽서를 요청하면 PROCESSING으로 저장되고 상세에서 보인다")
  void requestFromDiary() throws Exception {
    long a = member(), pet = pet(a, "GARDEN");
    long diary = diary(a, pet, "바닷가에서 노을을 보며 산책했다");

    var result =
        request(a, pet, diarySource(diary))
            .andExpect(status().isAccepted())
            .andExpect(jsonPath("$.postcardId").isNumber())
            .andExpect(jsonPath("$.status").value("PROCESSING"));
    long id = created(result);

    assertThat(jdbc.queryForObject("select consent_version from postcards where id=?", Integer.class, id))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("select consented_at from postcards where id=?", Timestamp.class, id))
        .isEqualTo(Timestamp.from(NOW));

    call(a, get("/api/v1/postcards/" + id + "?petId=" + pet))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PROCESSING"))
        .andExpect(jsonPath("$.source.kind").value("DIARY"))
        .andExpect(jsonPath("$.source.id").value(diary))
        .andExpect(jsonPath("$.imageUrl").value(nullValue()))
        .andExpect(jsonPath("$.title").value("콩이와 함께한 작은 순간"))
        .andExpect(jsonPath("$.text").value("바닷가에서 노을을 보며 산책했다"));
  }

  @Test
  @DisplayName("#125-S1 질문 답변으로 요청하면 답변 글과 첨부 순서상 첫 사진의 썸네일을 복사한다")
  void requestFromQuestionAnswer() throws Exception {
    long owner = member(), pet = pet(owner, "GARDEN");
    long second = answerAsset(owner, pet, false), first = answerAsset(owner, pet, false);
    long unavailable = answerAsset(owner, pet, false), voice = answerAsset(owner, pet, true);
    long answer = answer(owner, pet, voice, unavailable, first, second);
    jdbc.update("update media_assets set reference_count=0 where id=?", unavailable);

    long id = created(request(owner, pet, answerSource(answer))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("PROCESSING")));

    call(owner, get("/api/v1/postcards/" + id + "?petId=" + pet))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PROCESSING"))
        .andExpect(jsonPath("$.source.kind").value("QUESTION_ANSWER"))
        .andExpect(jsonPath("$.source.id").value(answer))
        .andExpect(jsonPath("$.text").value(ANSWER));
    assertThat(Files.readString(ROOT.resolve("sources/" + id + ".jpg")))
        .isEqualTo("thumbnail:" + storageKey(first));
  }

  @Test
  @DisplayName("#125-S2 그 아이의 답변이 아니거나 본인이 쓰지 않음")
  void rejectsWrongQuestionAnswerSource() throws Exception {
    long owner = member(), pet = pet(owner, "GARDEN"), other = pet(owner, "GARDEN");
    long family = member();
    long otherAnswer = answer(owner, other, answerAsset(owner, other, false));
    families.save(PetFamilyMember.join(pet, family, clock.instant()));
    long familyAnswer = answer(family, pet, answerAsset(family, pet, false));
    long diary = diary(owner, pet, "일기에만 있는 글", asset(owner, pet, false));
    // 일기와 답변의 ID가 우연히 같아도 세 거절 조건을 각각 확인한다.
    while (diary == otherAnswer || diary == familyAnswer) {
      diary = diary(owner, pet, "일기에만 있는 글");
    }
    long filesBefore = sourceFiles(), totalBefore = total();

    for (long id : List.of(otherAnswer, diary, familyAnswer)) {
      request(owner, pet, answerSource(id))
          .andExpect(result -> assertThat(result.getResponse().getStatus())
              .as("답변 원본 ID %s의 응답 상태", id).isEqualTo(404))
          .andExpect(jsonPath("$.code").value("NOT_FOUND"))
          .andExpect(jsonPath("$.message").value("해당 아이의 질문 또는 답변을 찾을 수 없어요."));
      assertThat(rows(pet) + rows(other)).as("답변 원본 ID %s 요청의 엽서 수", id).isZero();
      assertThat(used(owner)).as("답변 원본 ID %s 요청의 회원 사용 횟수", id).isZero();
      assertThat(total()).as("답변 원본 ID %s 요청의 전체 사용 횟수", id).isEqualTo(totalBefore);
      assertThat(sourceFiles()).as("답변 원본 ID %s 요청의 복사 사진 수", id).isEqualTo(filesBefore);
    }
  }

  @Test
  @DisplayName("#526-S2 가족이 쓴 일기로 요청하면 404이고 엽서·횟수·복사 사진이 늘지 않는다. 내가 쓴 일기로는 그대로 만든다")
  void rejectsFamilyDiary() throws Exception {
    long owner = member(), pet = pet(owner, "GARDEN");
    long family = member();
    families.save(PetFamilyMember.join(pet, family, clock.instant()));
    // 가족 기록 권한과 상관없이 작성자만 다르게 하려고, 소유자로 쓴 뒤 작성자를 바꾼다. 작성자 이름을 읽을 회원 행도 만든다
    diary(family, pet(family, "GARDEN"), "가족의 다른 아이 일기");
    long familyDiary = diary(owner, pet, "가족이 쓴 일기", asset(owner, pet, false));
    jdbc.update("update diary_entries set created_by=? where id=?", family, familyDiary);
    long own = diary(owner, pet, "내가 쓴 일기");
    long filesBefore = sourceFiles(), totalBefore = total();

    request(owner, pet, diarySource(familyDiary))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("일기를 찾을 수 없어요."));
    assertThat(rows(pet)).as("엽서").isZero();
    assertThat(used(owner)).as("회원 사용 횟수").isZero();
    assertThat(total()).as("전체 사용 횟수").isEqualTo(totalBefore);
    assertThat(sourceFiles()).as("복사 사진").isEqualTo(filesBefore);

    request(owner, pet, diarySource(own)).andExpect(status().isAccepted());
    assertThat(rows(pet)).as("내가 쓴 일기로 만든 엽서").isEqualTo(1);
  }

  @Test
  @DisplayName("#125-S7 원본을 읽는 사이 소유자가 바뀌면 403이고 엽서·횟수가 늘지 않는다")
  void rejectsWhenPetOwnerChangesDuringSourceRead() throws Exception {
    long owner = member(), newOwner = member(), pet = pet(owner, "GARDEN");
    long photo = answerAsset(owner, pet, false);
    long answer = answer(owner, pet, photo);
    long totalBefore = total();

    // 썸네일을 여는 시점은 답변 조회 뒤, 저장 트랜잭션이 시작되기 전이다.
    doAnswer(
            ignored -> {
              jdbc.update("update pets set owner_member_id=? where id=?", newOwner, pet);
              return new ByteArrayInputStream(new byte[] {1});
            })
        .when(mediaFiles)
        .open(storageKey(photo), "thumbnail");

    request(owner, pet, answerSource(answer))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    assertThat(jdbc.queryForObject("select owner_member_id from pets where id=?", Long.class, pet))
        .isEqualTo(newOwner);
    assertThat(rows(pet)).isZero();
    assertThat(used(owner)).isZero();
    assertThat(total()).isEqualTo(totalBefore);
  }

  @Test
  @DisplayName("#103-S2 만들 수 없는 요청은 거절되고 엽서·횟수·복사 사진이 늘지 않는다")
  void rejectedRequests() throws Exception {
    long a = member(), b = member();
    long active = pet(a, "ACTIVE"), garden = pet(a, "GARDEN"), other = pet(a, "GARDEN");
    long bPet = pet(b, "GARDEN");
    long activeDiary = diary(a, active, "산책");
    long otherDiary = diary(a, other, "다른 아이의 일기");
    long voice = diary(a, garden, "", asset(a, garden, true));
    long photo = asset(a, garden, false);
    long hiddenPhoto = diary(a, garden, "", photo);
    // 참조가 끊긴 사진은 일기 상세에서 available: false다.
    jdbc.update("update media_assets set reference_count=0 where id=?", photo);
    long text = diary(a, garden, "글");
    long filesBefore = sourceFiles(), totalBefore = total();

    request(a, active, diarySource(activeDiary))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.code").value("CONFLICT"));
    request(a, garden, diarySource(otherDiary))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    request(a, bPet, diarySource(text))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    for (String body :
        List.of(
            "{" + CONFIRMED_CONSENT + "}",
            diarySource(text).replace("\"DIARY\"", "\"WALK\""),
            withNote(text, "가".repeat(201))))
      request(a, garden, body)
          .andExpect(status().isBadRequest())
          .andExpect(jsonPath("$.code").value("VALIDATION"));
    for (long diary : List.of(voice, hiddenPhoto))
      request(a, garden, diarySource(diary))
          .andExpect(status().isConflict())
          .andExpect(
              jsonPath("$.message")
                  .value("그림으로 만들 내용이 부족해요. 다른 기록을 고르거나 설명을 더해 주세요."));

    assertThat(rows(active) + rows(garden) + rows(other) + rows(bPet)).isZero();
    assertThat(used(a)).isZero();
    assertThat(total()).isEqualTo(totalBefore);
    assertThat(sourceFiles()).isEqualTo(filesBefore);
  }

  @Test
  @DisplayName("#103-S3 회원당 하루 3장을 넘기면 거절하고, 지워도 횟수는 돌아오지 않는다")
  void memberDailyLimit() throws Exception {
    long a = member(), pet = pet(a, "GARDEN"), diary = diary(a, pet, "공원");
    long first = created(request(a, pet, diarySource(diary)).andExpect(status().isAccepted()));
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());

    request(a, pet, diarySource(diary))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("엽서는 베타 기간에 하루 3장까지 만들 수 있어요."));
    assertThat(rows(pet)).isEqualTo(3);

    jdbc.update("delete from postcards where id=?", first);
    request(a, pet, diarySource(diary)).andExpect(status().isConflict());
    assertThat(used(a)).isEqualTo(3);
  }

  @Test
  @DisplayName("#103-S3 [동시성] 같은 회원의 동시 요청은 남은 한 장만 받아들인다")
  void concurrentMemberLimit() throws Exception {
    long a = member(), pet = pet(a, "GARDEN"), diary = diary(a, pet, "공원");
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());

    var outcomes = race(List.of(() -> command(a, pet, diary), () -> command(a, pet, diary)));

    assertThat(outcomes).containsExactlyInAnyOrder("accepted", "PostcardLimitExceededException");
    assertThat(rows(pet)).isEqualTo(3);
  }

  @Test
  @DisplayName("#103-S3 [동시성] 전체 하루 상한에 닿으면 서로 다른 회원의 동시 요청 중 하나만 받아들인다")
  void concurrentTotalLimit() throws Exception {
    long c = member(), d = member();
    long cPet = pet(c, "GARDEN"), dPet = pet(d, "GARDEN");
    long cDiary = diary(c, cPet, "공원"), dDiary = diary(d, dPet, "바다");
    long before = total();
    jdbc.update(
        "insert into postcard_daily_total(usage_date, count) values (?, 99)"
            + " on conflict (usage_date) do update set count = 99",
        TODAY);
    try {
      var outcomes =
          race(List.of(() -> command(c, cPet, cDiary), () -> command(d, dPet, dDiary)));

      assertThat(outcomes).containsExactlyInAnyOrder("accepted", "PostcardLimitExceededException");
      assertThat(rows(cPet) + rows(dPet)).isEqualTo(1);
      request(c, cPet, diarySource(cDiary))
          .andExpect(status().isConflict())
          .andExpect(
              jsonPath("$.message").value("오늘은 엽서를 더 만들 수 없어요. 내일 다시 시도해 주세요."));
    } finally {
      jdbc.update("update postcard_daily_total set count=? where usage_date=?", before, TODAY);
    }
  }

  @Test
  @DisplayName("#103-S3 #103-S16 설정에서 회원당 제한을 바꾸면 요청과 남은 횟수가 따른다")
  void configuredLimit() throws Exception {
    long a = member(), pet = pet(a, "GARDEN"), diary = diary(a, pet, "공원");
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());

    call(a, get("/api/v1/postcards/usage?petId=" + pet))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.beta").value(true))
        .andExpect(jsonPath("$.dailyLimit").value(3))
        .andExpect(jsonPath("$.usedToday").value(1))
        .andExpect(jsonPath("$.remainingToday").value(2));

    doReturn(new PostcardPolicy(true, 4, 100)).when(policies).load();
    call(a, get("/api/v1/postcards/usage?petId=" + pet))
        .andExpect(jsonPath("$.dailyLimit").value(4))
        .andExpect(jsonPath("$.remainingToday").value(3));
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());
    request(a, pet, diarySource(diary)).andExpect(status().isAccepted());
    request(a, pet, diarySource(diary)).andExpect(status().isConflict());
  }

  @Test
  @DisplayName("#993-S1 #993-S2 관리자는 3장을 넘겨 만들고, 역할을 잃으면 같은 세션에서 요청과 남은 횟수에 3장 제한이 걸린다")
  void adminMemberLimit() throws Exception {
    long a = member(), pet = pet(a, "GARDEN"), diary = diary(a, pet, "공원");
    jdbc.update("update member set role='ADMIN' where id=?", a);
    // 역할을 회수한 뒤에도 토큰에는 ADMIN이 남는다. 앞뒤 요청에 같은 토큰을 쓴다.
    var token =
        jwt()
            .jwt(t -> t.subject("" + a).claim(JwtClaims.ROLE, "ADMIN"))
            .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    var postcardRequest =
        post("/api/v1/postcards?petId=" + pet)
            .contentType(MediaType.APPLICATION_JSON)
            .content(diarySource(diary))
            .with(token);
    var usageRequest = get("/api/v1/postcards/usage?petId=" + pet).with(token);

    for (int i = 0; i < 4; i++)
      mvc.perform(postcardRequest).andExpect(status().isAccepted());
    assertThat(used(a)).isEqualTo(4);
    mvc.perform(usageRequest)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.beta").value(true))
        .andExpect(jsonPath("$.dailyLimit").value(100))
        .andExpect(jsonPath("$.usedToday").value(4))
        .andExpect(jsonPath("$.remainingToday").value(96));

    jdbc.update("update member set role='USER' where id=?", a);
    mvc.perform(postcardRequest)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("엽서는 베타 기간에 하루 3장까지 만들 수 있어요."));
    assertThat(rows(pet)).isEqualTo(4);
    mvc.perform(usageRequest)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.dailyLimit").value(3))
        .andExpect(jsonPath("$.usedToday").value(4))
        .andExpect(jsonPath("$.remainingToday").value(0));
  }

  @Test
  @DisplayName("#993-S3 전체 하루 상한이 차면 관리자도 거절한다")
  void adminTotalLimit() throws Exception {
    long a = member(), pet = pet(a, "GARDEN"), diary = diary(a, pet, "공원");
    jdbc.update("update member set role='ADMIN' where id=?", a);
    jdbc.update("insert into postcard_daily_total(usage_date, count) values (?, 100)", TODAY);

    request(a, pet, diarySource(diary))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("오늘은 엽서를 더 만들 수 없어요. 내일 다시 시도해 주세요."));
    assertThat(rows(pet)).isZero();
  }

  @Test
  @DisplayName("#103-S12 사진이 있는 일기는 첫 사진의 썸네일을 엽서에 복사한다")
  void copiesFirstPhoto() throws Exception {
    long a = member(), pet = pet(a, "GARDEN");
    long p21 = asset(a, pet, false), p22 = asset(a, pet, false), p23 = asset(a, pet, false);
    long withText = diary(a, pet, "벤치에서 쉬었다", p21, p22);
    long photoOnly = diary(a, pet, "", p23);

    long first = created(request(a, pet, diarySource(withText)).andExpect(status().isAccepted()));
    long second = created(request(a, pet, diarySource(photoOnly)).andExpect(status().isAccepted()));

    assertThat(Files.readString(ROOT.resolve("sources/" + first + ".jpg")))
        .startsWith("jpeg:" + storageKey(p21));
    assertThat(Files.readString(ROOT.resolve("sources/" + second + ".jpg")))
        .startsWith("jpeg:" + storageKey(p23));
    assertThat(
            jdbc.queryForObject(
                "select source_photo_key from postcards where id=?", String.class, second))
        .isEqualTo(second + ".jpg");
    call(a, get("/api/v1/postcards/" + second + "?petId=" + pet)).andExpect(jsonPath("$.text").value(""));
  }

  @Test
  @DisplayName("#103-S15 글이 없으면 추가 설명을 문구로 쓰고, 글이 있으면 일기 글을 쓴다")
  void noteFillsMissingText() throws Exception {
    long a = member(), pet = pet(a, "GARDEN");
    long voice = diary(a, pet, "", asset(a, pet, true));
    long text = diary(a, pet, "산책길에서 만난 친구");
    String note = "공원 벤치 옆에서 낙엽을 밟으며 놀았다";

    long fromVoice = created(request(a, pet, withNote(voice, note)).andExpect(status().isAccepted()));
    long fromText = created(request(a, pet, withNote(text, note)).andExpect(status().isAccepted()));

    call(a, get("/api/v1/postcards/" + fromVoice + "?petId=" + pet))
        .andExpect(jsonPath("$.note").value(note))
        .andExpect(jsonPath("$.text").value(note));
    call(a, get("/api/v1/postcards/" + fromText + "?petId=" + pet))
        .andExpect(jsonPath("$.note").value(note))
        .andExpect(jsonPath("$.text").value("산책길에서 만난 친구"));
    assertThat(
            jdbc.queryForList(
                "select source_pet_species from postcards where pet_id=?", String.class, pet))
        .containsOnly("DOG");
  }

  @Test
  @DisplayName("#103-S2 입력 포트를 직접 불러도 동의가 없으면 거절하고 엽서·횟수가 늘지 않는다")
  void consentRequiredAtUseCase() {
    long a = member(), pet = pet(a, "GARDEN"), diary = diary(a, pet, "공원");
    long totalBefore = total();

    assertThatThrownBy(
            () ->
                requestUseCase.request(
                    new RequestPostcardCommand(
                        a, pet, "DIARY", diary, null, false, true, true,
                        PostcardConsentPolicy.CURRENT_VERSION)))
        .isInstanceOf(PostcardConsentRequiredException.class);
    assertThat(rows(pet)).isZero();
    assertThat(used(a)).isZero();
    assertThat(total()).isEqualTo(totalBefore);
  }

  @Test
  @DisplayName("#892-S3 제3자 제공 동의, 국외 이전 동의, 연령 확인과 현재 동의 버전이 있어야 엽서를 접수한다")
  void requiresCurrentConsent() throws Exception {
    long a = member(), pet = pet(a, "GARDEN");
    long diary = diary(a, pet, "공원", asset(a, pet, false));
    long totalBefore = total(), filesBefore = sourceFiles();
    String valid = diarySource(diary);
    var invalidBodies = new ArrayList<>(List.of(
        valid.replace("\"consentVersion\":1", "\"consentVersion\":2"),
        valid.replace("\"consentVersion\":1", "\"consentVersion\":0"),
        valid.replace(",\"consentVersion\":1", ""),
        valid.replace("\"consentVersion\":1", "\"consentVersion\":1.5"),
        valid.replace("\"consentVersion\":1", "\"consentVersion\":\"1\""),
        valid.replace(CONFIRMED_CONSENT, "\"consent\":true,\"adultConfirmed\":true")));
    for (String field : List.of("thirdPartyConsent", "overseasTransferConsent", "adultConfirmed")) {
      String confirmed = "\"" + field + "\":true";
      invalidBodies.add(valid.replace("," + confirmed, ""));
      for (String value : List.of("false", "\"true\"", "1")) {
        invalidBodies.add(valid.replace(confirmed, "\"" + field + "\":" + value));
      }
    }

    for (String body : invalidBodies) {
      assertDoesNotThrow(() -> {
        request(a, pet, body)
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION"));
      }, body);
      assertRejectedRequestDidNotWrite(a, pet, totalBefore, filesBefore, body);
    }

    for (var command : List.of(
        new RequestPostcardCommand(a, pet, "DIARY", diary, null, false, true, true, 1),
        new RequestPostcardCommand(a, pet, "DIARY", diary, null, true, false, true, 1),
        new RequestPostcardCommand(a, pet, "DIARY", diary, null, true, true, false, 1))) {
      assertThatThrownBy(() -> requestUseCase.request(command))
          .as("입력 포트 호출 %s", command)
          .isInstanceOf(PostcardConsentRequiredException.class);
      assertRejectedRequestDidNotWrite(a, pet, totalBefore, filesBefore, command.toString());
    }

    assertThat(worker.processNext()).isFalse();
    verify(generator, never()).generate(any());

    request(a, pet, diarySource(diary))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.status").value("PROCESSING"));
  }

  private void assertRejectedRequestDidNotWrite(
      long member, long pet, long totalBefore, long filesBefore, String attempt) throws Exception {
    assertThat(rows(pet)).as("%s 뒤 엽서 행 수", attempt).isZero();
    assertThat(used(member)).as("%s 뒤 회원 사용 횟수", attempt).isZero();
    assertThat(total()).as("%s 뒤 전체 사용 횟수", attempt).isEqualTo(totalBefore);
    assertThat(sourceFiles()).as("%s 뒤 복사한 사진 수", attempt).isEqualTo(filesBefore);
  }
}
