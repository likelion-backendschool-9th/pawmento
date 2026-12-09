package com.pawmento.member.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.pawmento.member.domain.MemberSuspension;

// 회원 기간 정지 저장소 (#1017). 같은 회원의 정지 저장은 회원 행을 잠근 트랜잭션 안에서만 한다
public interface MemberSuspensionPort {

	MemberSuspension save(MemberSuspension suspension);

	// 해제·안내 메일 상태만 바꾼다. 같은 트랜잭션에서 lock으로 읽은 정지에만 쓴다
	void update(MemberSuspension suspension);

	// 잠그지 않고 읽는다
	Optional<MemberSuspension> findActive(Long memberId, Instant now);

	// SELECT … FOR UPDATE. 해제와 안내 메일 발송이 같은 정지에서 줄을 선다 (#1017-R7)
	Optional<MemberSuspension> lock(Long suspensionId);

	// suspensionId 내림차순으로 limit건
	List<MemberSuspension> findRecent(Long memberId, int limit);
}
