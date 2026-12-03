package com.pawmento.pet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import com.jayway.jsonpath.JsonPath;
import com.pawmento.TestcontainersConfiguration;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.application.port.out.DeletePetFamilyMemberPort;
import com.pawmento.family.domain.PetFamilyMember;
import com.pawmento.pet.application.port.in.ChangePetOwnerCommand;
import com.pawmento.pet.application.port.in.ChangePetOwnerUseCase;
import com.pawmento.pet.application.port.out.LoadPetPort;
import com.pawmento.pet.application.port.out.SavePetPort;
import com.pawmento.pet.domain.Pet;
import com.pawmento.pet.domain.PetMode;
import com.pawmento.pet.domain.PetSpecies;
import com.pawmento.postcard.application.port.out.LoadPostcardPetPort;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = {
    "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
    "pawmento.media.worker.enabled=false", "pawmento.postcard.worker.enabled=false"
})
@AutoConfigureMockMvc
class AccessiblePetScenarioTest {
    private static final String ROOT = "/api/v1/pets/accessible";
    private static final AtomicLong MEMBERS = new AtomicLong(700000);
    private static final Path FRONTEND_CATALOG = Path.of("frontend/features/pet/types/petSpecies.ts");
    private static final Pattern FRONTEND_CODE = Pattern.compile(
            "^\\s+([A-Z][A-Z_]*): (?:\"[^\"]+\"|null),$", Pattern.MULTILINE);
    @Autowired MockMvc mvc;
    @Autowired SavePetPort savePet;
    @Autowired LoadPetPort loadPet;
    @Autowired SavePetFamilyMemberPort families;
    @Autowired DeletePetFamilyMemberPort deleteFamily;
    @Autowired ChangePetOwnerUseCase transfer;
    @Autowired TransactionTemplate transactions;
    @Autowired LoadPostcardPetPort postcardPets;

    @Test
    @DisplayName("#394-S1 소유·가족을 ID순으로 합치고 중복·타인 아이는 제외한다")
    void mergedList() throws Exception {
        long member = MEMBERS.incrementAndGet();
        long other = MEMBERS.incrementAndGet();
        long shared = pet(other, "CAT", PetMode.GARDEN, 2020, 4, null);
        long own = pet(member, "DOG", PetMode.ACTIVE, null, null);
        long yearOnly = pet(member, "DOG", PetMode.ACTIVE, 2020, null);
        pet(other, "OTHER", PetMode.ACTIVE, null, null);
        join(own, member);
        join(shared, member); // 가입 순서는 ID 순서와 다르다. 소유+가족 중복도 포함한다.
        String json = mvc.perform(get(ROOT).with(as(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].petId").value(shared))
                .andExpect(jsonPath("$[0].species").value("CAT"))
                .andExpect(jsonPath("$[0].mode").value("GARDEN"))
                .andExpect(jsonPath("$[0].accessRole").value("FAMILY"))
                .andExpect(jsonPath("$[0].birthYear").value(2020))
                .andExpect(jsonPath("$[0].birthMonth").value(4))
                .andExpect(jsonPath("$[0].birthPrecision").value("MONTH"))
                .andExpect(jsonPath("$[0].birthday").value(nullValue()))
                .andExpect(jsonPath("$[1].petId").value(own))
                .andExpect(jsonPath("$[1].accessRole").value("OWNER"))
                .andExpect(jsonPath("$[1].birthYear").value(nullValue()))
                .andExpect(jsonPath("$[1].birthMonth").value(nullValue()))
                .andExpect(jsonPath("$[1].birthPrecision").value(nullValue()))
                .andExpect(jsonPath("$[2].petId").value(yearOnly))
                .andExpect(jsonPath("$[2].birthYear").value(2020))
                .andExpect(jsonPath("$[2].birthMonth").value(nullValue()))
                .andExpect(jsonPath("$[2].birthPrecision").value("YEAR"))
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Object>read(json, "$[0].petId")).isInstanceOf(Number.class);
        for (long id : List.of(shared, own, yearOnly)) {
            String detail = mvc.perform(get(ROOT + "/" + id).with(as(member)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            List<Object> rows = JsonPath.read(json, "$[?(@.petId == " + id + ")]");
            assertThat(JsonPath.<Object>read(detail, "$")).isEqualTo(rows.getFirst());
        }
        mvc.perform(get(ROOT).with(as(MEMBERS.incrementAndGet())))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/v1/families/pets").with(as(member)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].joinedAt").exists());
    }

    @Test
    @DisplayName("#394-S2 [권한] 공통 목록·직접 조회는 비로그인 401이다")
    void unauthenticated() throws Exception {
        mvc.perform(get(ROOT)).andExpect(status().isUnauthorized());
        mvc.perform(get(ROOT + "/1")).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("#394-S2 비가족은 403, 없는 반려동물은 404다")
    void forbiddenAndMissing() throws Exception {
        long owner = MEMBERS.incrementAndGet();
        long id = pet(owner, "OTHER", PetMode.ACTIVE, null, null);
        mvc.perform(get(ROOT + "/" + id).with(as(MEMBERS.incrementAndGet())))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get(ROOT + "/" + Long.MAX_VALUE).with(as(owner)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    @DisplayName("#394-S3 소유자만 사진 URL을 받고 가족의 기존 관리·사진 접근은 차단한다")
    void photoAndManagementIsolation() throws Exception {
        long owner = MEMBERS.incrementAndGet();
        long family = MEMBERS.incrementAndGet();
        // 조회 응답의 사진 참조 노출 검사. 실제 업로드/가공은 기존 #130 시나리오가 담당한다.
        long id = pet(owner, "DOG", PetMode.ACTIVE, null, 1234567L);
        join(id, family);
        String photo = "/api/v1/pets/" + id + "/profile-photo/1234567";
        for (String path : List.of(ROOT, ROOT + "/" + id)) {
            String prefix = path.equals(ROOT) ? "$[0]" : "$";
            mvc.perform(get(path).with(as(owner))).andExpect(status().isOk())
                    .andExpect(jsonPath(prefix + ".profilePhoto.assetId").value(1234567))
                    .andExpect(jsonPath(prefix + ".profilePhoto.contentUrl").value(photo + "/content"))
                    .andExpect(jsonPath(prefix + ".profilePhoto.thumbnailUrl").value(photo + "/thumbnail"));
            mvc.perform(get(path).with(as(family))).andExpect(status().isOk())
                    .andExpect(jsonPath(prefix + ".profilePhoto").value(nullValue()));
        }
        mvc.perform(get("/api/v1/pets/" + id).with(as(family))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/pets").with(as(family))).andExpect(content().json("[]"));
        mvc.perform(patch("/api/v1/pets/" + id + "/mode").with(as(family))
                .contentType("application/json").content("{\"mode\":\"GARDEN\"}"))
                .andExpect(status().isForbidden());
        for (String suffix : List.of("/content", "/thumbnail")) {
            mvc.perform(get(photo + suffix).with(as(family))).andExpect(status().isForbidden());
        }
        assertThat(loadPet.findById(id).orElseThrow().getMode()).isEqualTo(PetMode.ACTIVE);
    }

    @Test
    @DisplayName("#394-S4 가족 이탈 뒤 다음 목록·직접 조회에서 접근할 수 없다")
    void leave() throws Exception {
        long owner = MEMBERS.incrementAndGet();
        long family = MEMBERS.incrementAndGet();
        long id = pet(owner, "DOG", PetMode.ACTIVE, null, null);
        join(id, family);
        mvc.perform(get(ROOT + "/" + id).with(as(family))).andExpect(status().isOk());
        mvc.perform(delete("/api/v1/families/members/me").param("petId", Long.toString(id)).with(as(family)))
                .andExpect(status().isNoContent());
        mvc.perform(get(ROOT).with(as(family))).andExpect(content().json("[]"));
        mvc.perform(get(ROOT + "/" + id).with(as(family))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("#394-S4 소유권 이전 뒤 새 소유자는 OWNER, 남은 이전 소유자는 FAMILY다")
    void transfer() throws Exception {
        long owner = MEMBERS.incrementAndGet();
        long next = MEMBERS.incrementAndGet();
        long id = pet(owner, "DOG", PetMode.GARDEN, 2020, 1234567L);
        join(id, next);
        transactions.executeWithoutResult(status -> {
            transfer.changeOwner(new ChangePetOwnerCommand(id, owner, next));
            // 실제 이전 계약처럼 새 소유자의 가족 행을 지워 소유 목록 경로만으로 조회하게 한다.
            assertThat(deleteFamily.delete(id, next)).isTrue();
            join(id, owner);
        });
        mvc.perform(get(ROOT + "/" + id).with(as(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessRole").value("FAMILY"))
                .andExpect(jsonPath("$.profilePhoto").value(nullValue()));
        mvc.perform(get(ROOT).with(as(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].petId").value(id))
                .andExpect(jsonPath("$[0].accessRole").value("FAMILY"))
                .andExpect(jsonPath("$[0].profilePhoto").value(nullValue()));
        mvc.perform(get(ROOT).with(as(next)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].petId").value(id))
                .andExpect(jsonPath("$[0].accessRole").value("OWNER"));
        mvc.perform(get(ROOT + "/" + id).with(as(next)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.accessRole").value("OWNER"));
        mvc.perform(get("/api/v1/pets/" + id).with(as(owner))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("#85-S15 기존과 직접 입력 종류의 다른 프로필 필드를 바꿔도 종류가 보존된다")
    void editsOtherFieldsWithoutChangingSpecies() throws Exception {
        long owner = MEMBERS.incrementAndGet();
        long legacy = pet(owner, "OTHER", PetMode.ACTIVE, null, null);
        long custom = savePet.save(Pet.restore(null, owner, "친구", "custom", PetSpecies.CUSTOM, null,
                null, PetMode.ACTIVE, null, null, null, null, "저빌"));

        for (long petId : List.of(legacy, custom)) {
            mvc.perform(patch("/api/v1/pets/" + petId).with(as(owner))
                    .contentType("application/json").content("{\"name\":\"새 이름\"}"))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("새 이름"));
        }
        mvc.perform(get("/api/v1/pets").with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].petId").value(legacy))
                .andExpect(jsonPath("$[0].species").value("OTHER"))
                .andExpect(jsonPath("$[1].petId").value(custom))
                .andExpect(jsonPath("$[1].customSpeciesName").value("저빌"));
        mvc.perform(get("/api/v1/pets/" + custom).with(as(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.species").value("CUSTOM"))
                .andExpect(jsonPath("$.customSpeciesName").value("저빌"));
    }

    @Test
    @DisplayName("#85-S18 공용 목록과 가족 조회에서 기존·기본·직접 입력 종류를 함께 읽는다")
    void readsLegacyStandardAndCustomSpecies() throws Exception {
        long owner = MEMBERS.incrementAndGet();
        long family = MEMBERS.incrementAndGet();
        long legacy = pet(family, "OTHER", PetMode.ACTIVE, null, null);
        long bird = pet(owner, "BIRD", PetMode.GARDEN, null, null);
        long custom = savePet.save(Pet.restore(null, owner, "친구", "custom", PetSpecies.CUSTOM, null,
                null, PetMode.ACTIVE, null, null, null, null, "저빌"));
        join(bird, family);
        join(custom, family);

        mvc.perform(get(ROOT).with(as(family))).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].petId").value(legacy))
                .andExpect(jsonPath("$[0].species").value("OTHER"))
                .andExpect(jsonPath("$[0].customSpeciesName").doesNotExist())
                .andExpect(jsonPath("$[1].species").value("BIRD"))
                .andExpect(jsonPath("$[1].accessRole").value("FAMILY"))
                .andExpect(jsonPath("$[2].customSpeciesName").value("저빌"));
        mvc.perform(get(ROOT + "/" + custom).with(as(family))).andExpect(status().isOk())
                .andExpect(jsonPath("$.species").value("CUSTOM"))
                .andExpect(jsonPath("$.customSpeciesName").value("저빌"));
        assertThat(postcardPets.loadOwned(owner, bird).species()).isEqualTo("BIRD");
        assertThat(postcardPets.loadOwned(owner, custom).species()).isEqualTo("CUSTOM");

        Path root = Path.of("").toAbsolutePath();
        while (root != null && !Files.isRegularFile(root.resolve(FRONTEND_CATALOG))) {
            root = root.getParent();
        }
        assertThat(root).as("프론트 동물 종류 목록의 저장소 루트").isNotNull();
        String catalog = Files.readString(root.resolve(FRONTEND_CATALOG));
        var codes = FRONTEND_CODE.matcher(catalog).results().map(match -> match.group(1)).toList();
        assertThat(codes).containsExactlyInAnyOrderElementsOf(
                Arrays.stream(PetSpecies.values()).map(Enum::name).toList());
    }

    private long pet(long owner, String species, PetMode mode, Integer birthYear, Long photo) {
        return pet(owner, species, mode, birthYear, null, photo);
    }

    private long pet(long owner, String species, PetMode mode, Integer birthYear, Integer birthMonth, Long photo) {
        Pet pet = Pet.restore(null, owner, "친구", "t" + MEMBERS.incrementAndGet(), PetSpecies.valueOf(species), null,
                null, mode, null, photo, birthYear, birthMonth);
        return savePet.save(pet);
    }
    private void join(long pet, long member) {
        families.save(PetFamilyMember.join(pet, member, Instant.now()));
    }
    private RequestPostProcessor as(long member) {
        return jwt().jwt(token -> token.subject(Long.toString(member)));
    }
}
