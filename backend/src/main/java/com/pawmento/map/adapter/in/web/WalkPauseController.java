package com.pawmento.map.adapter.in.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.pawmento.global.security.LoginMember;
import com.pawmento.map.application.port.in.SetWalkPauseUseCase;
import com.pawmento.map.domain.exception.WalkNotInProgressException;
import com.pawmento.map.domain.exception.WalkPauseStateConflictException;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/maps/walks")
@RequiredArgsConstructor
class WalkPauseController {

	private final SetWalkPauseUseCase setWalkPauseUseCase;

	@PutMapping("/{walkId}/pause-state")
	SetWalkPauseUseCase.Result set(@LoginMember Long memberId, @PathVariable Long walkId,
			@Valid @RequestBody PauseRequest request) {
		return setWalkPauseUseCase.set(memberId, walkId, request.paused(), request.expectedPauseVersion());
	}

	@ExceptionHandler(WalkPauseStateConflictException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	PauseError conflict(WalkPauseStateConflictException error) {
		return new PauseError("WALK_PAUSE_STATE_CONFLICT", error.getMessage());
	}

	@ExceptionHandler(WalkNotInProgressException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	PauseError closed() {
		return new PauseError("WALK_CLOSED", "이미 끝났거나 중단된 산책이에요.");
	}

	record PauseError(String code, String message) {}

	record PauseRequest(@NotNull Boolean paused, @NotNull @PositiveOrZero Long expectedPauseVersion) {}
}
