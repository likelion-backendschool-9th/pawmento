package com.pawmento.map.adapter.in.web;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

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
				request.latitude(), request.longitude(), request.recordedAt(), false), () -> WalkPhotoImage.normalize(request.photo()));
	}

	@GetMapping("/{activityId}/photo")
	ResponseEntity<byte[]> photo(@LoginMember Long memberId, @PathVariable Long walkId, @PathVariable UUID activityId) {
		byte[] image = activities.photo(memberId, walkId, activityId);
		if (image == null) return ResponseEntity.notFound().build();
		return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG).body(image);
	}

	record ActivityRequest(@NotNull UUID id, @NotNull Kind kind, @NotNull Double latitude,
			@NotNull Double longitude, @NotNull Instant recordedAt, String photo) {}
}
