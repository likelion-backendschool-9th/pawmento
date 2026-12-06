package com.pawmento.member.application.port.in;

import java.time.Instant;
import java.util.List;

// 관리자 가입 집계(#751)용. 범위 안에 가입을 마친 회원의 완료 시각을 회원당 하나씩 오름차순으로 돌려준다.
// 회원 id·개인정보는 주지 않는다. 권한 확인은 하지 않으며 관리자 쪽이 부르기 전에 한다 (#815)
public interface ListSignupCompletionsUseCase {

	List<Instant> list(ListSignupCompletionsQuery query);
}
