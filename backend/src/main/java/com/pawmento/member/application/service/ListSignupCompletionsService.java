package com.pawmento.member.application.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pawmento.member.application.port.in.ListSignupCompletionsQuery;
import com.pawmento.member.application.port.in.ListSignupCompletionsUseCase;
import com.pawmento.member.application.port.out.LoadSignupCompletionsPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ListSignupCompletionsService implements ListSignupCompletionsUseCase {

	private final LoadSignupCompletionsPort loadSignupCompletionsPort;

	@Override
	@Transactional(readOnly = true)
	public List<Instant> list(ListSignupCompletionsQuery query) {
		return loadSignupCompletionsPort.loadCompletedBetween(query.from(), query.toExclusive());
	}
}
