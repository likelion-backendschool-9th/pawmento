package com.pawmento.member.application.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.RecordLocationUsageCommand;
import com.pawmento.member.application.port.in.RecordLocationUsageUseCase;
import com.pawmento.member.application.port.out.SaveLocationUsagePort;

import lombok.RequiredArgsConstructor;

// 위치를 저장하는 요청과 같은 트랜잭션에서 확인자료를 남긴다(산책, 다이어리 위치) (#510-R1)
@Service
@RequiredArgsConstructor
public class RecordLocationUsageService implements RecordLocationUsageUseCase {

	private final SaveLocationUsagePort saveLocationUsagePort;

	private final Clock clock;

	// 부르는 쪽 트랜잭션 안에서만 부를 수 있다. 저장이 롤백되면 기록도 남지 않고, 기록이 실패하면 저장도 롤백된다
	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public void record(RecordLocationUsageCommand command) {
		Instant now = Instant.now(clock);
		saveLocationUsagePort.save(LocationUsages.toDomain(command), now, LocationUsages.day(now));
	}
}
