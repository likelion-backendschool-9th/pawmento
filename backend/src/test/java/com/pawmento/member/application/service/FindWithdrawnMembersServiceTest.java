package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.port.in.FindWithdrawnMembersQuery;
import com.pawmento.member.application.port.out.LoadMemberPort;
import com.pawmento.member.domain.Member;
import com.pawmento.member.domain.SignupCompletion;
import com.pawmento.member.domain.MemberRole;
import com.pawmento.member.domain.MemberStatus;

// 시나리오는 docs/mypage/feed.md의 #361-S18에 있다. 커뮤니티 응답 전체는 피드 2단계 시나리오 테스트가 확인한다
class FindWithdrawnMembersServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-02T03:00:00Z");

	private final LoadMemberPort loadMemberPort = mock(LoadMemberPort.class);
	private final FindWithdrawnMembersService service = new FindWithdrawnMembersService(loadMemberPort);

	@Test
	@DisplayName("#361-S18 받은 작성자 id 중 탈퇴 대기 회원과 하드 삭제돼 없는 회원을 돌려주고, 활동 중인 회원은 빼고, 빈 목록이면 빈 결과다")
	void findsWithdrawnAndDeletedMembers() {
		Member active = Member.restore(7L, "a@pawmento.test", "hash", "초코", "1234", MemberRole.USER, NOW, null,
				MemberStatus.ACTIVE, null, 1, null, null, 0L, SignupCompletion.UNKNOWN, null);
		Member withdrawn = Member.restore(8L, "b@pawmento.test", "hash", "보리", "0427", MemberRole.USER, NOW, null,
				MemberStatus.WITHDRAWN, NOW, 2, null, null, 0L, SignupCompletion.UNKNOWN, null);
		// 9는 하드 삭제돼 저장소가 돌려주지 않는다
		when(loadMemberPort.loadAllByIds(List.of(7L, 8L, 9L))).thenReturn(List.of(active, withdrawn));

		assertThat(service.find(new FindWithdrawnMembersQuery(List.of(7L, 8L, 9L)))).containsExactlyInAnyOrder(8L, 9L);
		assertThat(service.find(new FindWithdrawnMembersQuery(List.of()))).isEmpty();
	}
}
