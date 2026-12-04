package com.pawmento.member.application.port.in;

// 기록한 날부터 6개월이 지난 확인자료를 지우고 지운 줄 수를 돌려준다 (#510-R4)
public interface DeleteExpiredLocationUsageRecordsUseCase {
	int deleteExpired();
}
