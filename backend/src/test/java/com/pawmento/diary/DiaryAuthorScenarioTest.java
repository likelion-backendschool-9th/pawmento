package com.pawmento.diary;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.diary.application.exception.*;
import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.LoadDiaryAuthorNameForBackfillPort;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.member.application.port.in.*;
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
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(
    properties = {
      "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
      "pawmento.media.worker.enabled=false"
    })
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class DiaryAuthorScenarioTest {
  @Autowired MockMvc mvc;
  @Autowired SignUpTokens signUpTokens;
  @Autowired SignUpMemberUseCase members;
  @Autowired PetRegistrationPhotos pets;
  @Autowired SavePetFamilyMemberPort families;
  @Autowired CreateDiaryEntryUseCase create;
  @Autowired GetDiaryEntryUseCase get;
  @Autowired LoadDiaryAuthorNameForBackfillPort authors;
  @Autowired JdbcTemplate jdbc;
  @Autowired TransactionTemplate tx;
  @MockitoSpyBean GetMemberUseCase memberDetails;
  long owner, writer, pet;

  @BeforeEach
  void setup() {
    owner = member("소유주");
    writer = member("작성 가족");
    pet = pets.createReadyPet(owner, "보리", "DOG", null).petId();
    families.save(PetFamilyMember.join(pet, writer, Instant.now()));
  }

  long member(String name) {
    return members
        .signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", name))
        .id();
  }

  GetDiaryEntryResult create() {
    return create.create(
        new CreateDiaryEntryCommand(writer, pet, "함께한 하루", LocalDate.of(2026, 11, 17), "테스트 일기"));
  }

  String list() {
    return "/api/v1/diaries?petId=" + pet;
  }

  String detail(long id) {
    return "/api/v1/diaries/" + id + "?petId=" + pet;
  }

  @Test
  @DisplayName("#32-S30 작성자 이름을 body로 보내면 명시적 null도 거절하고 원본을 보존한다")
  void rejectsClientNames() throws Exception {
    var initial = create();
    var baseline = get.get(new GetDiaryEntryQuery(owner, pet, initial.diaryId()));
    for (String field :
        List.of(
            "\"author\":null",
            "\"author\":{\"memberId\":1,\"displayName\":\"위조\"}",
            "\"authorNameSnapshot\":\"위조\"",
            "\"displayName\":\"위조\"")) {
      mvc.perform(
              post(list())
                  .with(jwt().jwt(j -> j.subject("" + writer)))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content(
                      "{\"title\":\"테스트 일기\",\"content\":\"위조\",\"recordedDate\":\"2026-11-17\","
                          + field
                          + "}"))
          .andExpect(status().isBadRequest());
      mvc.perform(
              patch(detail(initial.diaryId()))
                  .with(jwt().jwt(j -> j.subject("" + writer)))
                  .contentType(MediaType.APPLICATION_JSON)
                  .content("{\"title\":\"테스트 일기\",\"content\":\"위조\",\"version\":0," + field + "}"))
          .andExpect(status().isBadRequest());
    }
    assertThat(get.get(new GetDiaryEntryQuery(owner, pet, initial.diaryId()))).isEqualTo(baseline);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from diary_entries where pet_id=?", Long.class, pet))
        .isEqualTo(1);
  }

  @Test
  @DisplayName("#32-S30 [장애] 빈 이름·조회 장애·회원 부재는 저장을 취소하고 실제 부재 조회는 바깥 트랜잭션을 유지한다")
  void failuresAreNotMissingMembers() {
    GetMemberUseCase target = AopTestUtils.getUltimateTargetObject(memberDetails);
    doReturn(new MemberResult(writer, "fixture@test.example", "  ", "0000", "USER"))
        .when(target)
        .get(new GetMemberQuery(writer));
    assertThatThrownBy(this::create).isInstanceOf(DiaryAuthorMemberNameInvalidException.class);
    assertThatThrownBy(() -> authors.loadNameForBackfill(writer))
        .isInstanceOf(DiaryAuthorMemberNameInvalidException.class);
    var outage = new DataAccessResourceFailureException("test-only lookup outage");
    doThrow(outage).when(target).get(new GetMemberQuery(writer));
    assertThatThrownBy(this::create)
        .isInstanceOf(DiaryPersistenceUnavailableException.class)
        .hasCause(outage);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from diary_entries where pet_id=?", Long.class, pet))
        .isZero();
    // 조회 장애 스텁을 지우고 실제 회원 조회 및 트랜잭션으로 확인한다.
    reset(target);
    tx.executeWithoutResult(
        status -> {
          assertThat(authors.loadNameForBackfill(Long.MAX_VALUE)).isEmpty();
          jdbc.update("update pets set name='커밋 확인' where id=?", pet);
        });
    assertThat(jdbc.queryForObject("select name from pets where id=?", String.class, pet))
        .isEqualTo("커밋 확인");
    jdbc.update("delete from member where id=?", writer);
    assertThatThrownBy(this::create).isInstanceOf(DiaryAuthorMemberNotFoundException.class);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from diary_entries where pet_id=?", Long.class, pet))
        .isZero();
  }
}
