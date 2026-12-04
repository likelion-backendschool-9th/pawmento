package com.pawmento.member.application.port.in;

// 위치정보 동의 여부를 값으로 돌려준다. 막지 않고, 회원 행을 잠그지 않는다.
// 업로드 세션처럼 동의 여부로 처리 방식을 고르는 곳이 쓴다. 저장을 막을 때는 CheckLocationConsentUseCase를 쓴다 (#678)
public interface GetLocationConsentUseCase {
	GetLocationConsentResult get(GetLocationConsentQuery query);
}
