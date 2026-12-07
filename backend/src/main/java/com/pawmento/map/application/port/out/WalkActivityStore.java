package com.pawmento.map.application.port.out;

import java.util.List;
import java.util.UUID;

import com.pawmento.map.application.port.in.WalkActivityUseCase.Activity;

public interface WalkActivityStore {
	List<Activity> listActivities(Long walkId);

	void insertActivity(Long walkId, Activity activity, byte[] photo);

	byte[] loadPhoto(Long walkId, UUID activityId);
}
