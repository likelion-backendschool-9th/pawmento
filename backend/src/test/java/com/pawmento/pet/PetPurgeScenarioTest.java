package com.pawmento.pet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.media.application.port.out.SaveMediaAssetPort;
import com.pawmento.media.domain.MediaAsset;
import com.pawmento.media.domain.StoredUpload;
import com.pawmento.media.domain.VerifiedMedia;
import com.pawmento.member.application.port.in.SignUpMemberUseCase;
import com.pawmento.pet.application.port.in.CreatePetCommand;
import com.pawmento.pet.application.port.in.CreatePetUseCase;
import com.pawmento.pet.application.port.in.PurgePetUseCase;
import com.pawmento.pet.application.port.in.UpdatePetProfilePhotoUseCase;
import com.pawmento.support.SignUpTokens;

// 시나리오는 docs/member/withdrawal.md의 6. 하드 삭제(#155-R6)의 도메인별 정리 포트(#155-S37, #511)에 있다.
// 회원 삭제와 묶는 것은 member의 마지막 PR이 한다. 하드 삭제 트랜잭션 안에서만 부르는 포트라 TransactionTemplate 안에서 부른다.
// 프로필 사진은 업로드·검증 흐름을 거치지 않으려고 검증을 마친 사진을 저장한 뒤 기존 프로필 사진 변경으로 연결한다
@SpringBootTest(properties = {
		"pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij",
		"pawmento.media.worker.enabled=false"
})
@Import(TestcontainersConfiguration.class)
class PetPurgeScenarioTest {

	@Autowired SignUpTokens signUpTokens;
	@Autowired SignUpMemberUseCase members;
	@Autowired CreatePetUseCase pets;
	@Autowired UpdatePetProfilePhotoUseCase photos;
	@Autowired SaveMediaAssetPort assets;
	@Autowired PurgePetUseCase purge;
	@Autowired TransactionTemplate tx;
	@Autowired JdbcTemplate jdbc;
	@Autowired Clock clock;

	@Test
	@DisplayName("#155-S37 반려동물을 지우면 행이 없어지고 같은 트랜잭션에서 프로필 사진 참조가 풀려 사진이 DELETING이다. 다른 반려동물과 그 사진은 그대로다. 하드 삭제 트랜잭션 밖에서는 부를 수 없다")
	void deleteWithProfilePhoto() {
		long owner = member();
		long target = pet(owner, "콩이");
		long photo = profilePhoto(owner, target);
		long other = pet(owner, "구름");
		long otherPhoto = profilePhoto(owner, other);

		assertThatThrownBy(() -> purge.delete(target))
				.as("트랜잭션 밖")
				.isInstanceOf(IllegalTransactionStateException.class);
		assertThat(exists(target)).isTrue();

		tx.executeWithoutResult(status -> purge.delete(target));

		assertThat(exists(target)).as("반려동물 행").isFalse();
		assertThat(state(photo)).as("프로필 사진").isEqualTo("DELETING");
		assertThat(references(photo)).as("프로필 사진 참조 수").isZero();
		assertThat(exists(other)).as("다른 반려동물").isTrue();
		assertThat(state(otherPhoto)).as("다른 반려동물의 사진").isEqualTo("READY");
		assertThat(references(otherPhoto)).as("다른 반려동물의 사진 참조 수").isEqualTo(1);
	}

	@Test
	@DisplayName("#155-S37 프로필 사진이 없는 반려동물도 지운다. 이미 지워진 반려동물이면 아무것도 하지 않는다")
	void deleteWithoutProfilePhoto() {
		long owner = member();
		long target = pet(owner, "보리");

		tx.executeWithoutResult(status -> purge.delete(target));

		assertThat(exists(target)).as("반려동물 행").isFalse();
		assertThatCode(() -> tx.executeWithoutResult(status -> purge.delete(target)))
				.as("이미 지워진 반려동물")
				.doesNotThrowAnyException();
	}

	long member() {
		return members
				.signUp(signUpTokens.command(UUID.randomUUID() + "@test.example", "Password123!", "반려동물 보호자"))
				.id();
	}

	long pet(long owner, String name) {
		return pets.create(new CreatePetCommand(owner, name, "DOG", null, null)).petId();
	}

	// 검증을 마친 사진을 저장하고 반려동물 프로필 사진으로 연결한다
	long profilePhoto(long owner, long pet) {
		var now = clock.instant().minusSeconds(60);
		var asset = MediaAsset.create(owner, pet, "PET_PROFILE", "file", "image/png", 10,
				UUID.randomUUID().toString(), now);
		asset.begin(now);
		asset.received(new StoredUpload(10, "a".repeat(64)), now);
		asset.validated(
				new VerifiedMedia(UUID.randomUUID().toString(), "image/png", 10, "a".repeat(64), null, 1, 1, 5L),
				now);
		long id = assets.save(asset).getId();
		photos.update(new UpdatePetProfilePhotoUseCase.Command(owner, pet, id));
		return id;
	}

	boolean exists(long pet) {
		return jdbc.queryForObject("select count(*) from pets where id = ?", Long.class, pet) > 0;
	}

	String state(long asset) {
		return jdbc.queryForObject("select status from media_assets where id = ?", String.class, asset);
	}

	int references(long asset) {
		return jdbc.queryForObject("select reference_count from media_assets where id = ?", Integer.class, asset);
	}

}
