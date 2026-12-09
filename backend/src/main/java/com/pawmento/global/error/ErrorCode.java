package com.pawmento.global.error;

// 에러 응답의 code 값. 프론트엔드는 이 값으로 에러 종류를 구분한다
public enum ErrorCode {

	// 로그인이 필요하거나 로그인 정보가 맞지 않음 (401)
	UNAUTHORIZED,
	// 로그인은 했지만 권한이 없음 (403)
	FORBIDDEN,
	// 접근 가능한 반려동물이 없어 커뮤니티를 이용할 수 없음 (403, #790)
	PET_REQUIRED,
	// 이용 정지 중이라 커뮤니티 글·댓글·좋아요·신고를 할 수 없음. 문구에 끝나는 시각과 사유가 있음 (403, #1017-R3)
	MEMBER_SUSPENDED,
	// 대상을 찾을 수 없음 (404)
	NOT_FOUND,
	// 이미 있는 값과 충돌 (409)
	CONFLICT,
	// 탈퇴 대기 중인 계정이라 로그인 대신 복구를 안내함 (409, #155-R3)
	WITHDRAWAL_PENDING,
	// 화면이 옛 약관을 보고 동의함. 정책을 다시 불러 보여 줘야 함 (409, #506-S4)
	CONSENT_OUTDATED,
	// 로그인은 했지만 지금 버전 약관에 동의하지 않아 동의 화면을 거쳐야 함 (403, #506-S5)
	CONSENT_REQUIRED,
	// 위치정보 이용약관에 동의하지 않아 위치 기능을 쓸 수 없음. 화면은 동의 시트를 띄움 (403, #506-S15)
	LOCATION_CONSENT_REQUIRED,
	DIARY_LOCATION_SHARE_CONFLICT,
	DIARY_LOCATION_WRITE_PROOF_REQUIRED,
	// 입력값이 규칙에 맞지 않음 (400)
	VALIDATION,
	// 서버 자체 요청량 제한 초과 (429)
	RATE_LIMIT_EXCEEDED,
	// 외부 서비스를 사용할 수 없음 (503)
	EXTERNAL_SERVICE_UNAVAILABLE,
	// 파일 저장소를 사용할 수 없음 (503)
	STORAGE_UNAVAILABLE,
	// 저장된 데이터가 규칙에 맞지 않는 등 서버 쪽 문제 (500)
	INTERNAL_ERROR

}
