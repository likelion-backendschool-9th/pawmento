package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.member.application.port.in.ChangeMemberNicknameCommand;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.application.port.out.SaveMemberPort;
import com.pawmento.member.domain.Member;

class ChangeMemberNicknameServiceTest {
	private static final Instant NOW = Instant.parse("2026-11-17T03:00:00Z");
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private final LoadMemberPort load = mock(LoadMemberPort.class);
	private final SaveMemberPort save = mock(SaveMemberPort.class);
	private final MemberTagGenerator tags = mock(MemberTagGenerator.class);
	// 실제 트랜잭션 없이, 넘겨받은 한 번의 시도를 그대로 실행하는 가짜
	private final TransactionTemplate transaction = mock(TransactionTemplate.class);
	private final ChangeMemberNicknameService service = new ChangeMemberNicknameService(load, save,
			Clock.fixed(NOW, SEOUL), tags, transaction);

	@BeforeEach
	void runAttemptsDirectly() {
		when(transaction.execute(any())).thenAnswer(
				invocation -> invocation.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
		when(save.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
	}

	@Test
	@DisplayName("#52-S3 [장애] 저장소 장애를 닉네임 한도 오류로 오인하지 않는다")
	void infrastructureFailureIsNotBusinessError() {
		when(load.loadForNicknameChange(1L)).thenReturn(Optional.of(member()));
		when(tags.next("콩이 보호자", "0427")).thenReturn("0581");
		IllegalStateException failure = new IllegalStateException("storage unavailable");
		when(save.save(any())).thenThrow(failure);
		assertThatThrownBy(() -> service.changeNickname(new ChangeMemberNicknameCommand(1L, "콩이 보호자")))
				.isSameAs(failure);
	}

	private Member member() {
		return Member.register("a@example.com", "hash", "보호자", "0427", NOW);
	}
}
