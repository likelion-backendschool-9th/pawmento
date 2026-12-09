package com.pawmento.member.application.port.out;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.pawmento.member.domain.AuthProvider;
import com.pawmento.member.domain.Member;

public interface LoadMemberPort {
	Optional<Member> loadById(Long id);

	Optional<Member> loadByEmail(String email);

	// 닉네임과 태그로 찾는다. 탈퇴 대기 회원도 그대로 돌려주므로 상태 확인은 부르는 쪽이 한다 (#361-S1)
	Optional<Member> loadByNicknameAndTag(String nickname, String tag);

	// 변경 확정까지 같은 회원의 닉네임 변경이 경합하지 않도록 조회한다.
	Optional<Member> loadForNicknameChange(Long memberId);

	// 본인 확인부터 탈퇴 저장까지 같은 회원의 다른 변경(비밀번호·닉네임)이 끼어들지 않도록 조회한다 (#155-S1)
	Optional<Member> loadForWithdrawal(Long memberId);

	// 공유 잠금으로 읽는다. 여러 요청이 함께 읽을 수 있지만, 끝날 때까지 탈퇴(배타 잠금)는 기다린다 (#155-S21)
	Optional<Member> loadForShare(Long memberId);

	// 같은 회원의 복구 요청이 동시에 와도 한 번만 복구되도록 잠그고 읽는다 (#155-S12)
	Optional<Member> loadForRestore(Long memberId);

	// 동의 저장이 그 사이 커밋된 탈퇴를 옛 상태로 덮지 않도록 잠그고 읽는다 (#506-S9, #532 리뷰)
	Optional<Member> loadForConsent(Long memberId);

	// 로그인 방법을 세고 떼는 동안 같은 회원의 소셜 계정 해제끼리 줄을 세우도록 잠그고 읽는다 (#109-S14).
	// 비밀번호 설정은 이 잠금을 쓰지 않는다. 지금은 방법을 늘리기만 해서 괜찮지만, 비밀번호를 지우는 기능을 만들면 이 잠금을 함께 써야 한다
	Optional<Member> loadForLoginMethodChange(Long memberId);

	// 같은 회원의 정지 요청끼리 줄을 세워 지금 정지가 하나만 생기게 잠그고 읽는다 (#1017-R1)
	Optional<Member> loadForSuspension(Long memberId);

	// 소셜 회원을 제공자와 제공자 사용자 id로 찾는다
	Optional<Member> loadByProvider(AuthProvider provider, String providerUserId);

	// 여러 회원을 한 번의 쿼리로 읽는다. 없는 id는 결과에서 빠진다
	List<Member> loadAllByIds(Collection<Long> ids);

}
