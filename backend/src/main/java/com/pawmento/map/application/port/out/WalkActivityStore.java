package com.pawmento.map.application.port.out;

import java.util.List;

import com.pawmento.map.application.port.in.WalkActivityUseCase.Activity;

public interface WalkActivityStore {
	List<Activity> listActivities(Long walkId);

	void insertActivity(Long walkId, Activity activity);
}
