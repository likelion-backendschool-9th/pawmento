package com.pawmento.map.application;

import static org.assertj.core.api.Assertions.*;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.family.application.port.in.*;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.map.application.exception.*;
import com.pawmento.map.application.port.in.SearchLocationsQuery;
import com.pawmento.map.application.port.in.SearchLocationsQuery.Kind;
import com.pawmento.map.application.port.out.CheckMapPinReadAccessPort;
import com.pawmento.map.application.service.PrepareLocationSearchService;
import com.pawmento.member.application.port.in.*;
import com.pawmento.pet.application.port.in.*;
import com.pawmento.support.SignUpTokens;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class LocationSearchAccessTest {
  @Autowired CheckMapPinReadAccessPort access;
  @Autowired SignUpMemberUseCase members;
  @Autowired SignUpTokens tokens;
  @Autowired CreatePetUseCase pets;
  @Autowired SavePetFamilyMemberPort family;
  @Autowired LeaveFamilyUseCase leave;
  @Autowired WithdrawMemberUseCase withdraw;
  @Autowired ApplicationContext context;
  @Autowired RequestMappingHandlerMapping mappings;

  @Test
  @DisplayName("#585-S1 실제 가족 접근은 소유주·가족 허용, 비가족·이탈·탈퇴 후 거부")
  void currentFamilyAccess() {
    long owner = member(), relative = member(), stranger = member();
    long pet = pets.create(new CreatePetCommand(owner, "보리", "DOG", null, null)).petId();
    family.save(PetFamilyMember.join(pet, relative, Instant.now()));
    var service = new PrepareLocationSearchService(access);
    for (Kind kind : Kind.values()) {
      assertThatCode(() -> service.prepare(query(owner, pet, kind))).doesNotThrowAnyException();
      assertThatCode(() -> service.prepare(query(relative, pet, kind))).doesNotThrowAnyException();
      assertThatThrownBy(() -> service.prepare(query(stranger, pet, kind))).isInstanceOf(MapPinAccessDeniedException.class);
    }
    leave.leave(new LeaveFamilyCommand(relative, pet));
    assertThatThrownBy(() -> service.prepare(query(relative, pet, Kind.PLACE))).isInstanceOf(MapPinAccessDeniedException.class);
    family.save(PetFamilyMember.join(pet, relative, Instant.now()));
    withdraw.withdraw(new WithdrawMemberCommand(relative, "correct-password", null, null));
    assertThatThrownBy(() -> service.prepare(query(relative, pet, Kind.ADDRESS))).isInstanceOf(MapPinAccessDeniedException.class);
    assertThatThrownBy(() -> service.prepare(query(owner, Long.MAX_VALUE, Kind.PLACE))).isInstanceOf(MapPinPetNotFoundException.class);
    assertThatThrownBy(() -> service.prepare(null)).isInstanceOf(InvalidLocationSearchRequestException.class);
  }

  @Test
  @DisplayName("#585-S4 기반 추가 뒤 앱은 기동하되 준비 서비스와 공개 검색 API는 등록하지 않는다")
  void remainsDisconnected() {
    assertThat(context.getBeansOfType(PrepareLocationSearchService.class)).isEmpty();
    assertThat(mappings.getHandlerMethods().keySet().stream()
        .flatMap(mapping -> mapping.getPatternValues().stream()))
        .noneMatch(path -> path.contains("/maps/location-search"));
  }

  private long member() {
    return members.signUp(tokens.command(UUID.randomUUID() + "@example.com", "correct-password", "보호자")).id();
  }

  private SearchLocationsQuery query(long member, long pet, Kind kind) {
    return new SearchLocationsQuery(member, pet, kind, "서울숲");
  }
}
