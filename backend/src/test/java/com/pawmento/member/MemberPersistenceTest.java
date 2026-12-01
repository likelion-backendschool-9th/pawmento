package com.pawmento.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import com.pawmento.TestcontainersConfiguration;
import com.pawmento.member.application.port.in.ChangeMemberNicknameCommand;
import com.pawmento.member.application.port.in.ChangeMemberNicknameUseCase;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.exception.MemberNicknameLimitException;
import com.pawmento.member.application.exception.DuplicateSocialAccountException;
import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.application.service.MemberTagGenerator;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "pawmento.auth.jwt-secret=test-only-jwt-secret-0123456789-abcdefghij")
class MemberPersistenceTest {
	@Autowired
	private SaveMemberPort saveMemberPort;
	@Autowired
	private LoadMemberPort loadMemberPort;
	@Autowired
	private ChangeMemberNicknameUseCase changeNickname;
	@Autowired
    private MemberTagGenerator tags;

	@Test
	@DisplayName("#52-S4 [동시성] 같은 회원의 동시 닉네임 변경 중 하나만 성공하고 한도가 보존된다")
	void simultaneousChangesConsumeLimitOnce() throws Exception {
		Long id = saveMemberPort.save(Member.register(uniqueEmail(), "hash", "보호자", tags.next("보호자"), Instant.now())).getId();
		CyclicBarrier start = new CyclicBarrier(2);
		try (var executor = Executors.newFixedThreadPool(2)) {
			Callable<Boolean> first = () -> attempt(start, id, "첫번째");
			Callable<Boolean> second = () -> attempt(start, id, "두번째");
			var a = executor.submit(first);
			var b = executor.submit(second);
			assertThat(List.of(a.get(10, TimeUnit.SECONDS), b.get(10, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(true, false);
		}
		assertThat(loadMemberPort.loadById(id).orElseThrow().getNickname()).isIn("첫번째", "두번째");
	}

	@Test
	@DisplayName("#109-S18 처음 소셜 가입은 회원과 소셜 계정을 함께 저장한다")
	void saveSocialStoresMemberAndAccount() {
		String email = uniqueEmail();
		String sub = "g-" + UUID.randomUUID();

		Member saved = saveMemberPort.saveSocial(Member.registerSocial(email, "다윗", tags.next("다윗"), Instant.now()),
				AuthProvider.GOOGLE, sub);

		assertThat(loadMemberPort.loadByEmail(email)).map(Member::getId).contains(saved.getId());
		assertThat(loadMemberPort.loadByProvider(AuthProvider.GOOGLE, sub)).map(Member::getId)
				.contains(saved.getId());
	}

	@Test
	@DisplayName("#109-S18 소셜 계정 저장이 실패하면 새 회원도 남지 않는다")
	void saveSocialRollsBackMemberWhenAccountFails() {
		String sub = "g-" + UUID.randomUUID();
		saveMemberPort.saveSocial(Member.registerSocial(uniqueEmail(), "먼저", tags.next("먼저"), Instant.now()),
				AuthProvider.GOOGLE, sub);
		String newEmail = uniqueEmail();

		assertThatThrownBy(() -> saveMemberPort.saveSocial(Member.registerSocial(newEmail, "나중", tags.next("나중"), Instant.now()),
				AuthProvider.GOOGLE, sub))
				.isInstanceOf(DuplicateSocialAccountException.class);

		assertThat(loadMemberPort.loadByEmail(newEmail)).isEmpty();
	}

	private boolean attempt(CyclicBarrier start, Long id, String nickname) throws Exception {
		start.await(5, TimeUnit.SECONDS);
		try {
			changeNickname.changeNickname(new ChangeMemberNicknameCommand(id, nickname));
			return true;
		}
		catch (MemberNicknameLimitException e) {
			return false;
		}
	}

	private String uniqueEmail() {
		return UUID.randomUUID() + "@example.com";
	}
}
