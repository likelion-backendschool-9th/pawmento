package com.pawmento.map.application.port.out;

public interface HasLocationConsentPort {

	/**
	 * 회원이 지금 버전의 위치정보 이용약관에 동의한 상태인지 값으로 돌려준다. 막지 않고 회원 행을 잠그지 않는다.
	 * 저장된 산책 위치를 외부 지도에 보내기 전에 묻는다. 동의 확인 스위치와 관계없이 확인한다 (#979 리뷰)
	 */
	boolean hasConsent(Long memberId);

}
