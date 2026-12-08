package com.pawmento.inquiry.adapter.out.member;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.pawmento.inquiry.application.port.out.LoadInquirySendersPort;
import com.pawmento.member.application.port.in.FindWithdrawnMembersQuery;
import com.pawmento.member.application.port.in.FindWithdrawnMembersUseCase;
import com.pawmento.member.application.port.in.ListMemberProfilesQuery;
import com.pawmento.member.application.port.in.ListMemberProfilesUseCase;
import com.pawmento.member.application.port.in.MemberProfileResult;

import lombok.RequiredArgsConstructor;

// community의 PostAuthorAdapter와 같은 방식으로 닉네임·태그와 탈퇴 여부를 읽는다 (#956-R3)
@Component
@RequiredArgsConstructor
class InquirySenderAdapter implements LoadInquirySendersPort {
	private final ListMemberProfilesUseCase profiles;
	private final FindWithdrawnMembersUseCase withdrawn;

	@Override
	public Map<Long, Sender> load(Collection<Long> memberIds) {
		List<Long> ids = memberIds.stream().distinct().toList();
		if (ids.isEmpty()) return Map.of();
		Map<Long, Sender> senders = new HashMap<>();
		for (MemberProfileResult profile : profiles.list(new ListMemberProfilesQuery(ids))) {
			senders.put(profile.memberId(), new Sender(profile.nickname(), profile.tag(), false));
		}
		// 탈퇴 처리 중인 회원은 위에서 원래 이름으로 들어왔으므로 덮어쓴다
		for (Long id : withdrawn.find(new FindWithdrawnMembersQuery(ids))) {
			senders.put(id, Sender.WITHDRAWN);
		}
		return senders;
	}
}
