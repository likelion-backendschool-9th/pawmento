package com.pawmento.pet;

import static org.assertj.core.api.Assertions.*;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.family.application.port.in.*;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.member.application.port.out.HardDeleteMemberPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.ConsentPolicy;
import com.pawmento.member.domain.Member;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.pet.application.port.out.SavePetPort;
import com.pawmento.pet.domain.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.*;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(properties = {
    "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
    "pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"
})
@Import(TestcontainersConfiguration.class)
@AutoConfigureMockMvc
class PetSelectionScenarioTest {
  private static final String ROOT = "/api/v1/pets/selection";
  private static final AtomicInteger TAGS = new AtomicInteger(3000);
  @Autowired MockMvc mvc;
  @Autowired SaveMemberPort members;
  @Autowired SavePetPort pets;
  @Autowired com.pawmento.pet.application.port.out.DeletePetPort petStorage;
  @Autowired com.pawmento.diary.application.port.in.CreateDiaryEntryUseCase createDiary;
  @Autowired com.pawmento.diary.application.port.in.DeleteDiaryEntryUseCase deleteDiary;
  @Autowired SavePetFamilyMemberPort families;
  @Autowired LeaveFamilyUseCase leave;
  @Autowired ChangePetSelectionUseCase change;
  @Autowired GetPetSelectionUseCase read;
  @Autowired PurgePetUseCase purge;
  @Autowired HardDeleteMemberPort hardDelete;
  @Autowired TransactionTemplate tx;
  @Autowired JdbcTemplate jdbc;
  private final List<Long> fixtureMembers = new ArrayList<>();
  private final List<Long> fixturePets = new ArrayList<>();

  @AfterEach
  void removeOwnFixtures() {
    // 공유 컨텍스트의 고정 회원 ID 테스트에 이 클래스의 실제 가입 회원/아이를 남기지 않는다.
    // 전체 테이블을 비우거나 다른 테스트의 행을 변경하지 않는다.
    tx.executeWithoutResult(s -> {
      for (long petId : fixturePets) {
        jdbc.update("delete from pet_family_members where pet_id=?", petId);
        purge.delete(petId);
      }
      for (long memberId : fixtureMembers) hardDelete.hardDelete(memberId, Instant.now());
    });
  }

  private Member member() {
    var m = Member.register(UUID.randomUUID() + "@example.com", "hash",
        "선택" + UUID.randomUUID().toString().substring(0, 8), "1234", Instant.now());
    m.agreeConsent(ConsentPolicy.VERSION);
    var saved = members.save(m);
    fixtureMembers.add(saved.getId());
    return saved;
  }
  private long pet(long owner) {
    long petId = pets.save(Pet.create(owner, "보리", "" + TAGS.incrementAndGet(),
        PetSpecies.DOG, null, java.time.LocalDate.now()));
    fixturePets.add(petId);
    return petId;
  }
  private void join(long pet, long member) {
    tx.executeWithoutResult(s -> families.save(PetFamilyMember.join(pet, member, Instant.now())));
  }
  private ResultActions getSelection(long member) throws Exception {
    return mvc.perform(get(ROOT).with(jwt().jwt(j -> j.subject("" + member))));
  }
  private ResultActions putSelection(long member, long pet, long version) throws Exception {
    return mvc.perform(put(ROOT).with(jwt().jwt(j -> j.subject("" + member)))
        .contentType("application/json").content("{\"petId\":" + pet + ",\"version\":" + version + "}"));
  }

  @Test
  @DisplayName("#626-S1 본인 계정 선택을 세션 간 복원하고 조회만으로 쓰지 않으며 초기 버전 재사용을 거부한다")
  void storesAndRestoresAccountSelection() throws Exception {
    long owner = member().getId(), family = member().getId();
    long own = pet(owner), shared = pet(family);
    join(shared, owner);
    getSelection(owner).andExpect(status().isOk()).andExpect(jsonPath("$.petId").value(nullValue()))
        .andExpect(jsonPath("$.version").value(0)).andExpect(header().string("Cache-Control", "no-store"));
    assertThat(jdbc.queryForObject("select count(*) from pet_selection where member_id=?", Long.class, owner)).isZero();
    putSelection(owner, own, 0).andExpect(status().isOk())
        .andExpect(jsonPath("$.petId").value(own)).andExpect(jsonPath("$.version").value(1));
    putSelection(owner, own, 0).andExpect(status().isConflict());
    putSelection(owner, own, 1).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
    putSelection(owner, shared, 0).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"));
    getSelection(owner).andExpect(jsonPath("$.petId").value(own)).andExpect(jsonPath("$.version").value(1));
    putSelection(owner, shared, 1).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
    // 각 요청은 새 JWT 인증 컨텍스트다. 가족 구성원의 기본 선택은 서로 독립적이다.
    putSelection(family, shared, 0).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
    getSelection(owner).andExpect(jsonPath("$.petId").value(shared)).andExpect(jsonPath("$.version").value(2));
    getSelection(family).andExpect(jsonPath("$.petId").value(shared)).andExpect(jsonPath("$.version").value(1));
  }

  @Test
  @DisplayName("#626-S5 [권한] 본인 설정만 바꾸며 비로그인·타인 아이·입력 오류를 거부하고 이탈한 가족의 선택은 숨긴다")
  void enforcesOwnershipAndFamilyAccess() throws Exception {
    var owner = member(); long family = member().getId(), stranger = member().getId();
    long shared = pet(owner.getId()); join(shared, family);
    mvc.perform(get(ROOT)).andExpect(status().isUnauthorized());
    mvc.perform(put(ROOT).contentType("application/json").content("{\"petId\":1,\"version\":0}"))
        .andExpect(status().isUnauthorized());
    putSelection(stranger, shared, 0).andExpect(status().isForbidden());
    putSelection(owner.getId(), Long.MAX_VALUE, 0).andExpect(status().isNotFound());
    for (String body : List.of("{}", "{\"petId\":1}", "{\"petId\":null,\"version\":0}",
        "{\"petId\":0,\"version\":0}", "{\"petId\":1,\"version\":-1}"))
      assertThat(mvc.perform(put(ROOT).with(jwt().jwt(j -> j.subject("" + owner.getId())))
          .contentType("application/json").content(body)).andReturn().getResponse().getStatus())
          .as("body=%s", body).isEqualTo(400);
    putSelection(family, shared, 0).andExpect(status().isOk());
    leave.leave(new LeaveFamilyCommand(family, shared));
    getSelection(family).andExpect(status().isOk()).andExpect(jsonPath("$.petId").value(nullValue()))
        .andExpect(jsonPath("$.version").value(1));
    putSelection(family, shared, 1).andExpect(status().isForbidden());
    owner.withdraw(Instant.now()); members.save(owner);
    assertThatThrownBy(() -> change.change(new ChangePetSelectionCommand(owner.getId(), shared, 0)))
        .isInstanceOf(com.pawmento.pet.application.exception.PetAccessDeniedException.class);
  }

  @Test
  @DisplayName("#626-S1 [동시성] 동시에 처음 고르거나 같은 버전으로 바꾸면 하나만 저장하고 다른 요청은 409다")
  void concurrentInitialAndLaterSelections() throws Exception {
    long member = member().getId();
    long a = pet(member), b = pet(member), c = pet(member);
    compete(member, a, b, 0);
    var current = read.get(new GetPetSelectionQuery(member));
    assertThat(current.version()).isEqualTo(1);
    var others = List.of(a, b, c).stream().filter(id -> !id.equals(current.petId())).toList();
    compete(member, others.get(0), others.get(1), 1);
    assertThat(read.get(new GetPetSelectionQuery(member)).version()).isEqualTo(2);
    assertThat(jdbc.queryForObject("select count(*) from pet_selection where member_id=?", Long.class, member)).isEqualTo(1);
  }
  private void compete(long member, long a, long b, long version) throws Exception {
    var ready = new CountDownLatch(2); var start = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var results = new ArrayList<Future<Integer>>();
      for (long pet : List.of(a, b)) results.add(pool.submit(() -> {
        ready.countDown();
        if (!start.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("start timeout");
        return putSelection(member, pet, version).andReturn().getResponse().getStatus();
      }));
      try {
        assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue(); start.countDown();
        assertThat(List.of(results.get(0).get(10, TimeUnit.SECONDS), results.get(1).get(10, TimeUnit.SECONDS)))
            .containsExactlyInAnyOrder(200, 409);
      } finally { start.countDown(); }
    }
  }

  @Test
  @DisplayName("#626-S5 [동시성] 가족 제외 트랜잭션 뒤 잠금이 풀리면 선택 저장도 최신 관계로 거부한다")
  void familyRemovalPrecedesSelection() throws Exception {
    long owner = member().getId(), family = member().getId(), pet = pet(owner);
    join(pet, family);
    var removed = new CountDownLatch(1); var release = new CountDownLatch(1);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var removal = pool.submit(() -> tx.executeWithoutResult(s -> {
        leave.leave(new LeaveFamilyCommand(family, pet)); removed.countDown();
        try {
          if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("release timeout");
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
      }));
      try {
        assertThat(removed.await(10, TimeUnit.SECONDS)).isTrue();
        var selection = pool.submit(() -> putSelection(family, pet, 0).andReturn().getResponse().getStatus());
        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(5)).until(() ->
            jdbc.queryForObject("select count(*) from pg_stat_activity where wait_event_type='Lock'"
                + " and query like '%from pets where id =%'", Long.class) > 0);
        release.countDown(); removal.get(10, TimeUnit.SECONDS);
        assertThat(selection.get(10, TimeUnit.SECONDS)).isEqualTo(403);
        assertThat(read.get(new GetPetSelectionQuery(family)).petId()).isNull();
        assertThat(read.get(new GetPetSelectionQuery(family)).version()).isZero();
      } finally { release.countDown(); }
    }
  }

  @Test
  @DisplayName("#626-S4 아이 삭제·내부 파기는 선택을 비우고 버전을 올리며 회원 하드 삭제는 설정을 함께 제거한다")
  void deletionCleanupPreservesVersion() throws Exception {
    long owner = member().getId(), a = pet(owner), b = pet(owner);
    putSelection(owner, a, 0).andExpect(status().isOk());
    var diary = createDiary.create(new com.pawmento.diary.application.port.in.CreateDiaryEntryCommand(
        owner, a, "기록이 있어 삭제되지 않는 아이", java.time.LocalDate.now(), "남겨 둔 하루"));
    try {
      // 바깥 트랜잭션 없는 저장소 직접 호출도 설정 정리/아이 삭제를 함께 롤백해야 한다.
      assertThatThrownBy(() -> petStorage.deleteById(a))
          .isInstanceOf(com.pawmento.pet.application.exception.PetHasRecordsException.class);
      assertThat(read.get(new GetPetSelectionQuery(owner)).petId()).isEqualTo(a);
      assertThat(read.get(new GetPetSelectionQuery(owner)).version()).isEqualTo(1);
    } finally {
      deleteDiary.delete(new com.pawmento.diary.application.port.in.DeleteDiaryEntryCommand(
          owner, a, diary.diaryId(), diary.version()));
    }
    assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
      purge.delete(a);
      throw new IllegalStateException("downstream cleanup failed");
    })).isInstanceOf(IllegalStateException.class);
    assertThat(read.get(new GetPetSelectionQuery(owner)).petId()).isEqualTo(a);
    assertThat(read.get(new GetPetSelectionQuery(owner)).version()).isEqualTo(1);
    mvc.perform(delete("/api/v1/pets/" + a).with(jwt().jwt(j -> j.subject("" + owner))))
        .andExpect(status().isNoContent());
    getSelection(owner).andExpect(jsonPath("$.petId").value(nullValue())).andExpect(jsonPath("$.version").value(2));
    putSelection(owner, b, 1).andExpect(status().isConflict());
    putSelection(owner, b, 2).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(3));
    // 시작 시 스키마 재적용은 설정을 초기화하지 않는다.
    String sql = new org.springframework.core.io.ClassPathResource("db/pet-selection-schema.sql")
        .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    tx.executeWithoutResult(s -> { jdbc.execute(sql); jdbc.execute(sql); });
    assertThat(read.get(new GetPetSelectionQuery(owner)).version()).isEqualTo(3);
    tx.executeWithoutResult(s -> purge.delete(b));
    assertThat(read.get(new GetPetSelectionQuery(owner)).petId()).isNull();
    assertThat(read.get(new GetPetSelectionQuery(owner)).version()).isEqualTo(4);
    tx.executeWithoutResult(s -> hardDelete.hardDelete(owner, Instant.now()));
    assertThat(jdbc.queryForObject("select count(*) from pet_selection where member_id=?", Long.class, owner)).isZero();
  }
}
