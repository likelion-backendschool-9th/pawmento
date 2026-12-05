package com.pawmento.map.application.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.pawmento.map.application.port.in.ListMapPinsQuery;
import com.pawmento.map.application.port.in.ListMapPinsResult;
import com.pawmento.map.application.port.in.ListMapPinsUseCase;
import com.pawmento.map.application.port.out.CheckMapPinReadAccessPort;
import com.pawmento.map.application.port.out.LoadMapPinsPort;
import com.pawmento.map.application.port.out.RecordLocationUsagePort;
import com.pawmento.map.domain.DiaryLocation;
import com.pawmento.map.domain.LocationSource;
import com.pawmento.map.domain.MapArea;

@Service
class ListMapPinsService implements ListMapPinsUseCase {

	// 한 번에 돌려주는 핀의 최대 개수. 넘으면 잘렸다고 알려 준다
	private static final int MAX_PINS = 500;

	private final LoadMapPinsPort loadMapPinsPort;
	private final CheckMapPinReadAccessPort access;
	private final RecordLocationUsagePort usage;
	private final TransactionTemplate readOnly;
	private final boolean familySharingEnabled;

	// 공용 TransactionTemplate 빈을 읽기 전용으로 바꾸면 다른 서비스도 바뀌므로 이 서비스의 템플릿을 따로 만든다
	ListMapPinsService(LoadMapPinsPort loadMapPinsPort, CheckMapPinReadAccessPort access,
			RecordLocationUsagePort usage, PlatformTransactionManager transactionManager,
			@Value("${pawmento.location.family-sharing-enabled:false}") boolean familySharingEnabled) {
		this.loadMapPinsPort = loadMapPinsPort;
		this.access = access;
		this.usage = usage;
		this.readOnly = new TransactionTemplate(transactionManager);
		this.readOnly.setReadOnly(true);
		this.familySharingEnabled = familySharingEnabled;
	}

	// 조회는 읽기 전용 트랜잭션으로 끝내고, 그 뒤 응답 전에 다른 가족의 핀을 보여 준 사실을 남긴다.
	// 읽기 트랜잭션 안에서 남기면 커넥션을 하나 더 쥐어 조회가 몰릴 때 커넥션 풀을 서로 기다릴 수 있다 (#510-R3, #677 리뷰).
	// 기록이 실패하면 응답도 실패한다. 보여 줄 위치의 기록 없이 응답이 나가지 않게 한다
	@Override
	public ListMapPinsResult list(ListMapPinsQuery query) {
		MapArea area = toArea(query);
		List<DiaryLocation> found = readOnly.execute(status -> {
			access.requireAccess(query.memberId(), query.petId());
			// 하나를 더 읽어, 최대 개수를 넘는 핀이 있는지 알아낸다
			return loadMapPinsPort.loadInArea(query.petId(), familySharingEnabled ? null : query.memberId(), area,
					MAX_PINS + 1);
		});
		List<DiaryLocation> shown = found.stream().limit(MAX_PINS).toList();
		recordFamilyView(query.memberId(), shown);
		List<ListMapPinsResult.Pin> pins = shown.stream()
			.map(location -> new ListMapPinsResult.Pin(location.getDiaryId(), location.getLatitude(),
					location.getLongitude(), location.getPlaceName()))
			.toList();
		return new ListMapPinsResult(pins, found.size() > MAX_PINS);
	}

	// 다른 가족이 남긴 핀만 남긴다. 같은 주인·출처는 한 번만 보낸다. 내 핀만 보이면 부르지 않는다 (#510-S6)
	private void recordFamilyView(Long viewerId, List<DiaryLocation> shown) {
		List<RecordLocationUsagePort.ViewedPin> viewed = shown.stream()
			.filter(location -> !location.getCreatedBy().equals(viewerId))
			.map(location -> new RecordLocationUsagePort.ViewedPin(location.getCreatedBy(),
					location.getSource() == LocationSource.PHOTO_EXIF))
			.distinct()
			.toList();
		if (!viewed.isEmpty()) {
			usage.recordFamilyView(viewerId, viewed);
		}
	}

	private MapArea toArea(ListMapPinsQuery query) {
		return MapArea.of(query.minLatitude(), query.minLongitude(), query.maxLatitude(), query.maxLongitude());
	}

}
