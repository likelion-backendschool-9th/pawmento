package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.List;

import com.pawmento.member.domain.Member;

// 보관 대상 회원(탈퇴하지 않았거나 탈퇴 시각이 cutoff보다 뒤)을 id 내림차순으로, beforeId보다 작은 것부터 limit명 읽는다 (#959)
public interface LoadRetainedMembersPort {

	List<Member> loadRetainedBefore(long beforeId, Instant cutoff, int limit);
}
