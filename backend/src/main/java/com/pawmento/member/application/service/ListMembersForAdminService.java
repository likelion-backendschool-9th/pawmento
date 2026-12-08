package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.AdminMemberPage;
import com.pawmento.member.application.port.in.AdminMemberResult;
import com.pawmento.member.application.port.in.ListMembersForAdminQuery;
import com.pawmento.member.application.port.in.ListMembersForAdminUseCase;
import com.pawmento.member.application.port.out.LoadRetainedMembersPort;
import com.pawmento.member.domain.Member;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListMembersForAdminService implements ListMembersForAdminUseCase {

	private final LoadRetainedMembersPort loadRetainedMembersPort;
	private final Clock clock;

	@Override
	@Transactional(readOnly = true)
	public AdminMemberPage list(ListMembersForAdminQuery query) {
		// 커서가 없으면 첫 페이지다. 쿼리에 null 처리를 두지 않으려고 가장 큰 값으로 바꾼다
		long beforeId = query.beforeMemberId() == null ? Long.MAX_VALUE : query.beforeMemberId();
		// 한 명 찾기(#883)의 isRestorableAt(now)와 같은 기준이다. 탈퇴 시각이 이보다 뒤면 보관 중이다
		Instant cutoff = Instant.now(clock).minus(Member.RETENTION);
		List<Member> found = loadRetainedMembersPort.loadRetainedBefore(beforeId, cutoff, query.size() + 1);
		List<AdminMemberResult> members = found.stream().limit(query.size()).map(AdminMemberResult::from).toList();
		return new  AdminMemberPage(members, found.size() > query.size());
	}
	
}
