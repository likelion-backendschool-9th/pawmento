package com.pawmento.map.adapter.in.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.pawmento.global.security.LoginMember;
import com.pawmento.map.application.port.in.WalkActivityUseCase;
import com.pawmento.map.application.port.in.WalkActivityUseCase.Activity;
import com.pawmento.map.application.port.in.WalkActivityUseCase.Kind;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/maps/walks/{walkId}/activities")
@RequiredArgsConstructor
class WalkActivityController {
	private final WalkActivityUseCase activities;

	@GetMapping
	List<Activity> list(@LoginMember Long memberId, @PathVariable Long walkId) {
		return activities.list(memberId, walkId);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.NO_CONTENT)
	void add(@LoginMember Long memberId, @PathVariable Long walkId, @RequestBody @Valid ActivityRequest request) {
		activities.add(memberId, walkId, new Activity(request.id(), request.kind(),
				request.latitude(), request.longitude(), request.recordedAt()));
	}

	record ActivityRequest(@NotNull UUID id, @NotNull Kind kind, @NotNull Double latitude,
			@NotNull Double longitude, @NotNull Instant recordedAt) {}
}
