package com.pawmento.member.application.service;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.LoadLocationRevocationStatusesUseCase;
import com.pawmento.member.application.port.out.LoadLocationRevocationPort;
import com.pawmento.member.application.port.out.LocationRevocationJob;
import com.pawmento.member.domain.LocationRevocationStatus;

import lombok.RequiredArgsConstructor;

// 읽기만 하므로 회원 행을 잠그지 않는다. 읽은 직후 처리기가 작업을 끝낼 수 있지만, 화면은 다시 읽을 때 새 상태를 본다 (#1019-R1)
@Service
@RequiredArgsConstructor
public class LoadLocationRevocationStatusesService implements LoadLocationRevocationStatusesUseCase {

	private final LoadLocationRevocationPort loadLocationRevocationPort;

	@Override
	@Transactional(readOnly = true)
	public Map<Long, LocationRevocationStatus> statuses(Collection<Long> revocationIds) {
		List<Long> ids = revocationIds.stream().distinct().toList();
		if (ids.isEmpty()) {
			return Map.of();
		}
		return loadLocationRevocationPort.findAllByIds(ids).stream()
				.collect(Collectors.toMap(LocationRevocationJob::id, LocationRevocationJob::status));
	}
}
