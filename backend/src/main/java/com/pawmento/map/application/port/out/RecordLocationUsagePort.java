package com.pawmento.map.application.port.out;

// 위치정보 이용·제공사실 확인자료를 남긴다. 판단과 저장은 member가 하고 지도는 좌표를 넘기지 않는다 (#510-R2)
public interface RecordLocationUsagePort {

	// 산책 시작·좌표 저장과 같은 트랜잭션에서, 위치정보 동의 확인 뒤에 부른다. 같은 날이면 한 줄만 남는다 (#510-S1)
	void recordWalk(Long memberId);

}
