package com.pawmento.family.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.family.application.exception.InviteCodeNotFoundException;
import com.pawmento.family.application.port.in.JoinFamilyCommand;
import com.pawmento.family.application.port.out.CheckMemberWithdrawnPort;
import com.pawmento.family.application.port.out.ConsumePetInviteCodePort;
import com.pawmento.family.application.port.out.LoadPetFamilyMemberPort;
import com.pawmento.family.application.port.out.LoadPetInviteCodePort;
import com.pawmento.family.application.port.out.LoadPetSummaryPort;
import com.pawmento.family.application.port.out.LockPetOwnerPort;
import com.pawmento.family.application.port.out.SavePetFamilyMemberPort;
import com.pawmento.family.domain.PetInviteCode;

/**
 * 잠금 뒤 같은 반려동물의 코드가 다른 행으로 바뀌거나 코드 소비에 실패하는 경우를 확인한다.
 */
class JoinFamilyServiceTest {

	private static final Long PET = 10L;
	private static final Long OWNER = 1L;
	private static final Long JOINER = 3L;
	private static final String CODE = "K7Q2M9XA";
	private static final Instant NOW = Instant.parse("2026-11-24T03:00:00Z");
	private static final Long CODE_ID = 77L;

	private final InviteCodes inviteCodes = new InviteCodes("test-secret");
	private final String hash = inviteCodes.hash(CODE);

	private final LoadPetInviteCodePort load = mock(LoadPetInviteCodePort.class);
	private final LockPetOwnerPort lock = mock(LockPetOwnerPort.class);
	private final LoadPetFamilyMemberPort families = mock(LoadPetFamilyMemberPort.class);
	private final ConsumePetInviteCodePort consume = mock(ConsumePetInviteCodePort.class);
	private final SavePetFamilyMemberPort save = mock(SavePetFamilyMemberPort.class);
	// 기본값 false: 탈퇴하지 않은 회원
	private final CheckMemberWithdrawnPort withdrawn = mock(CheckMemberWithdrawnPort.class);
	private final Clock clock = mock(Clock.class);

	private final JoinFamilyService service = new JoinFamilyService(
			inviteCodes, load, lock, families, consume, save, mock(LoadPetSummaryPort.class), withdrawn, clock);

	@BeforeEach
	void setUp() {
		when(clock.instant()).thenReturn(NOW);
		when(load.loadByCodeHash(hash)).thenReturn(Optional.of(storedCode(CODE_ID, PET)));
		when(lock.lockOwnerId(PET)).thenReturn(Optional.of(OWNER));
		when(consume.consume(any(), any())).thenReturn(true);
	}

	@Test
	@DisplayName("#133-S18 [동시성] 잠금 뒤 다시 읽은 코드가 같은 해시의 다른 행이면 404이고, 코드도 멤버십도 건드리지 않는다")
	void sameHashDifferentRowAfterLock() {
		// 처음 읽은 코드는 지워지고, 같은 값이 새 행으로 다시 발급된 상황
		when(load.loadByCodeHash(hash)).thenReturn(
				Optional.of(storedCode(CODE_ID, PET)),
				Optional.of(storedCode(CODE_ID + 1, PET)));

		assertThatThrownBy(() -> service.join(new JoinFamilyCommand(JOINER, CODE)))
				.isInstanceOf(InviteCodeNotFoundException.class);
		verify(families, never()).existsByPetIdAndMemberId(any(), any());
		verify(consume, never()).consume(any(), any());
		verify(save, never()).save(any());
	}

	@Test
	@DisplayName("#133-S5 소비가 실패하면(다른 요청이 먼저 썼음) 404이고 가족을 만들지 않는다")
	void consumedByOther() {
		when(consume.consume(any(), any())).thenReturn(false);

		assertThatThrownBy(() -> service.join(new JoinFamilyCommand(JOINER, CODE)))
				.isInstanceOf(InviteCodeNotFoundException.class);
		verify(save, never()).save(any());
	}

	// DB에서 읽어 온 코드처럼 id가 있다. 한 시간 전에 발급해 아직 23시간 남았다
	private PetInviteCode storedCode(Long id, Long petId) {
		Instant issuedAt = NOW.minusSeconds(3600);
		return PetInviteCode.restore(id, petId, hash, OWNER, issuedAt.plus(PetInviteCode.VALID_FOR), issuedAt);
	}
}
