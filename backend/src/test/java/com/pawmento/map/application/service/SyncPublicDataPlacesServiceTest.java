package com.pawmento.map.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.map.application.exception.PublicDataSyncFailedException;
import com.pawmento.map.application.exception.PlaceSyncLockLostException;
import com.pawmento.map.application.port.in.SyncPublicDataPlacesCommand;
import com.pawmento.map.application.port.in.SyncPublicDataPlacesResult;
import com.pawmento.map.application.port.out.AppliedPlaces;
import com.pawmento.map.application.port.out.CheckPlaceSyncAdminPort;
import com.pawmento.map.application.port.out.LocalDataSnapshot;
import com.pawmento.map.application.port.out.ShelterSnapshot;
import com.pawmento.map.application.port.out.PlaceSyncLockPort;
import com.pawmento.map.domain.LocalDataRecord;
import com.pawmento.map.domain.PlaceCategory;
import com.pawmento.map.domain.PlaceDraft;
import com.pawmento.map.domain.ShelterRecord;

// 시나리오는 docs/map/animal-places.md(#172-S5, S9, S20, S22)에 있다. 가져오기의 판단(신뢰할 수 있는 전체 스냅샷인가, 무엇을 몇 건 반영하는가)을
// 가짜 포트로 확인한다. 실제 저장과 한 트랜잭션 반영은 PlaceSyncPersistenceTest가 확인한다
class SyncPublicDataPlacesServiceTest {

	// 대학로동물병원의 좌표
	private static final String X = "199947.178659";
	private static final String Y = "453593.826987";

	private static LocalDataRecord active(String id) {
		return new LocalDataRecord(id, "영업/정상", "병원 " + id, "서울특별시 종로구 1", null, "0222733233", X, Y,
				"2026-11-21 21:31:41");
	}

	private static List<LocalDataRecord> actives(int count) {
		List<LocalDataRecord> rows = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			rows.add(active("id-" + i));
		}
		return rows;
	}

	// 가짜 저장소: 기존 건수를 정해 두고, 반영 호출을 기록한다
	private static class FakeStore {

		int existing;

		// 보이는 정보로 합쳐 센 기존 수. 정하지 않으면 existing과 같다(중복이 없는 기존 데이터)
		Integer existingDistinct;

		AppliedPlaces applied = new AppliedPlaces(0, 0, 0);

		final List<List<PlaceDraft>> calls = new ArrayList<>();

		int count(PlaceCategory category) {
			return existing;
		}

		AppliedPlaces replace(PlaceCategory category, List<PlaceDraft> drafts) {
			calls.add(drafts);
			return applied;
		}

	}

	private static SyncPublicDataPlacesService service(LocalDataSnapshot snapshot, FakeStore store) {
		return newService(category -> snapshot, new StorePlacesPortStub(store), new FakeLocks(), new FakeAdmin());
	}

	private static SyncPublicDataPlacesResult sync(SyncPublicDataPlacesService service) {
		return service.sync(new SyncPublicDataPlacesCommand("HOSPITAL"));
	}

	// 병원·미용만 확인하는 시험은 보호센터 포트를 쓰지 않는다. 쓰면 바로 실패한다
	private static SyncPublicDataPlacesService newService(com.pawmento.map.application.port.out.LoadLocalDataPort loader,
			com.pawmento.map.application.port.out.StorePlacesPort store, PlaceSyncLockPort locks,
			CheckPlaceSyncAdminPort admin) {
		return newService(loader, () -> {
			throw new AssertionError("보호센터를 부르면 안 되는 시험입니다");
		}, store, locks, admin);
	}

	private static SyncPublicDataPlacesService newService(com.pawmento.map.application.port.out.LoadLocalDataPort loader,
			com.pawmento.map.application.port.out.LoadShelterDataPort shelters,
			com.pawmento.map.application.port.out.StorePlacesPort store, PlaceSyncLockPort locks,
			CheckPlaceSyncAdminPort admin) {
		return new SyncPublicDataPlacesService(loader, shelters, store, locks, admin);
	}

	private static ShelterRecord shelter(String id) {
		return new ShelterRecord(id, "센터 " + id, "서울특별시 종로구 1", "02-733-9006", "37.57", "126.98", "09:00", "18:00",
				"토요일+일요일", "2026-01-02");
	}

	private static SyncPublicDataPlacesService shelterService(List<ShelterRecord> rows, FakeStore store) {
		return newService(category -> {
			throw new AssertionError("병원·미용을 부르면 안 되는 시험입니다");
		}, () -> new ShelterSnapshot(500, rows), new StorePlacesPortStub(store), new FakeLocks(), new FakeAdmin());
	}

	@Test
	@DisplayName("#172-S5 거르기 전의 고유 관리번호 수가 totalCount와 다르거나, 수집하는 동안 totalCount가 바뀌거나, 필수 항목이 빠진 행이 하나라도 있으면 아무것도 반영하지 않고 실패한다")
	void rejectsUntrustedSnapshot() {
		// 고유 관리번호 수가 totalCount와 다르다
		{
			var store = new FakeStore();

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(4, 4, actives(3)), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOTAL_COUNT_MISMATCH));
			assertThat(store.calls).isEmpty();
		}
		// 수집하는 동안 totalCount가 바뀌었다
		{
			var store = new FakeStore();

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(3, 4, actives(3)), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOTAL_COUNT_CHANGED));
			assertThat(store.calls).isEmpty();
		}
		// 필수 항목이 빠진 행이 있다
		{
			var rows = new ArrayList<>(actives(2));
			rows.add(new LocalDataRecord("x", "영업/정상", null, "주소", null, null, X, Y, null));
			var store = new FakeStore();

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(3, 3, rows), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.MISSING_FIELDS));
			assertThat(store.calls).isEmpty();
		}
		// 필수 항목(관리번호·상태·이름·좌표 항목)이 빠졌거나 관리번호·이름이 비어 있는 행
		for (LocalDataRecord incomplete : new LocalDataRecord[] {
				new LocalDataRecord(null, "영업/정상", "병원", "주소", null, null, X, Y, null),
				new LocalDataRecord("MNG-1", null, "병원", "주소", null, null, X, Y, null),
				new LocalDataRecord("MNG-1", "영업/정상", null, "주소", null, null, X, Y, null),
				new LocalDataRecord("MNG-1", "영업/정상", "병원", "주소", null, null, null, Y, null),
				new LocalDataRecord("MNG-1", "영업/정상", "병원", "주소", null, null, X, null, null),
				new LocalDataRecord("", "영업/정상", "병원", "주소", null, null, X, Y, null),
				new LocalDataRecord("  ", "영업/정상", "병원", "주소", null, null, X, Y, null),
				new LocalDataRecord("MNG-1", "영업/정상", "", "주소", null, null, X, Y, null),
				new LocalDataRecord("MNG-1", "영업/정상", "  ", "주소", null, null, X, Y, null) }) {
			var rows = new ArrayList<>(actives(2));
			rows.add(incomplete);
			var incompleteStore = new FakeStore();

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(3, 3, rows), incompleteStore)))
				.as("%s", incomplete)
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.MISSING_FIELDS));
			assertThat(incompleteStore.calls).isEmpty();
		}
	}

	@Test
	@DisplayName("#172-S5 [경계] 거른 뒤 저장할 건수가 기존의 절반 미만이면 실패하고, 절반이면 반영한다. 기존이 없으면 건수와 상관없다. 폐업 행이 많아도 totalCount와 고유 관리번호가 맞으면 신뢰할 수 있는 스냅샷이지만, 모두 제외돼 기존의 절반 미만이면 막는다")
	void rejectsTooFewPlaces() {
		// 절반 기준
		{
			var store = new FakeStore();
			store.existing = 10;

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(4, 4, actives(4)), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOO_FEW_PLACES));
			assertThat(store.calls).isEmpty();

			assertThat(sync(service(new LocalDataSnapshot(5, 5, actives(5)), store)).saved()).isEqualTo(5);
			assertThat(store.calls).hasSize(1);

			var empty = new FakeStore();
			assertThat(sync(service(new LocalDataSnapshot(1, 1, actives(1)), empty)).saved()).isEqualTo(1);
		}
		// 폐업 행만 온 경우
		{
			var closed = new ArrayList<LocalDataRecord>();
			for (int i = 0; i < 4; i++) {
				closed.add(new LocalDataRecord("c-" + i, "폐업", "폐업병원", "주소", null, null, X, Y, null));
			}
			var store = new FakeStore();
			store.existing = 10;

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(4, 4, closed), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOO_FEW_PLACES));
		}
	}

	private static List<ShelterRecord> shelters(int count) {
		var rows = new ArrayList<ShelterRecord>();
		for (int i = 0; i < count; i++) {
			rows.add(shelter("s-" + i));
		}
		return rows;
	}

	@Test
	@DisplayName("#172-S9 보호센터는 totalCount가 없어도 받은 건수가 요청한 수(500)보다 적으면 끝까지 받은 것으로 보고 반영하며, 위도·경도 항목이 없는 센터는 좌표 없음으로 제외한다. 받은 행이 없거나, 요청한 만큼 꽉 차게 왔거나, 등록번호가 겹치거나, 필수 항목(등록번호·이름)이 빠졌거나, 모든 센터가 좌표가 없으면 아무것도 반영하지 않고 실패한다")
	void syncsSheltersOnlyFromACompleteResponse() {
		// 받은 건수가 요청한 수보다 적으면 반영한다
		{
			var store = new FakeStore();

			var result = shelterService(List.of(shelter("a")), store).sync(new SyncPublicDataPlacesCommand("SHELTER"));

			assertThat(result.saved()).isEqualTo(1);
		}
		// 위도·경도 항목이 아예 없는 센터는 제외하고, 모두 없으면 실패한다
		{
			var store = new FakeStore();
			var noCoordinates = new ShelterRecord("x", "좌표 항목 없는 센터", "주소", null, null, null, null, null, null, null);

			var result = shelterService(List.of(shelter("a"), noCoordinates), store)
				.sync(new SyncPublicDataPlacesCommand("SHELTER"));

			assertThat(result.read()).isEqualTo(2);
			assertThat(result.saved()).isEqualTo(1);
			assertThat(result.noCoordinates()).isEqualTo(1);

			assertThatThrownBy(() -> shelterService(List.of(noCoordinates), new FakeStore())
				.sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> {
							assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.MISSING_FIELDS);
							assertThat(e.retryable()).isFalse();
						});
		}
		// 위도나 경도 한쪽만 없거나 둘 다 빈 값이어도 필수 항목 누락이 아니라 좌표 없음으로 제외한다
		var partial = shelterService(List.of(shelter("a"),
				new ShelterRecord("p1", "위도 없는 센터", null, null, null, "127.0", null, null, null, null),
				new ShelterRecord("p2", "경도 없는 센터", null, null, "37.5", null, null, null, null, null),
				new ShelterRecord("p3", "좌표가 빈 센터", null, null, "", "", null, null, null, null)), new FakeStore())
			.sync(new SyncPublicDataPlacesCommand("SHELTER"));
		assertThat(partial.saved()).isEqualTo(1);
		assertThat(partial.noCoordinates()).isEqualTo(3);
		// 받은 행이 하나도 없다
		{
			var store = new FakeStore();
			store.existing = 339;

			assertThatThrownBy(() -> shelterService(List.of(), store).sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.EMPTY_SNAPSHOT));
			assertThat(store.calls).isEmpty();
		}
		// 요청한 만큼 꽉 차게 왔다
		{
			var store = new FakeStore();
			var rows = new ArrayList<ShelterRecord>();
			for (int i = 0; i < 500; i++) {
				rows.add(shelter("id-" + i));
			}

			assertThatThrownBy(() -> shelterService(rows, store).sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.POSSIBLY_TRUNCATED));
			assertThat(store.calls).isEmpty();
		}
		// 등록번호가 겹치거나 이름이 없다
		{
			var store = new FakeStore();

			assertThatThrownBy(() -> shelterService(List.of(shelter("a"), shelter("a")), store)
				.sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.DUPLICATE_IDS));
			var noName = new ShelterRecord("x", null, "주소", null, "37.5", "127.0", null, null, null, null);
			assertThatThrownBy(() -> shelterService(List.of(shelter("a"), noName), store)
				.sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.MISSING_FIELDS));
			assertThat(store.calls).isEmpty();
		}
		// 등록번호가 공백이거나 이름이 빈 행은 필수 항목 누락이다
		for (ShelterRecord incomplete : new ShelterRecord[] {
				new ShelterRecord(" ", "센터", null, null, "37.5", "127.0", null, null, null, null),
				new ShelterRecord("x", "", null, null, "37.5", "127.0", null, null, null, null) }) {
			var incompleteStore = new FakeStore();
			assertThatThrownBy(() -> shelterService(List.of(shelter("a"), incomplete), incompleteStore)
				.sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.as("%s", incomplete)
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.MISSING_FIELDS));
			assertThat(incompleteStore.calls).isEmpty();
		}
	}

	@Test
	@DisplayName("#172-S9 [경계] 보호센터는 저장할 건수가 기존의 90% 이상이면 반영하고(기존 336곳이면 303곳은 반영, 302곳은 실패) 그보다 적으면 지도를 비우지 않고 실패한다. 병원·미용은 totalCount 검사가 따로 있어서 기존의 절반 이상이면 반영한다")
	void sheltersKeepAtLeastNinetyPercent() {
		// 저장될 센터가 기존의 90%보다 적으면(경계 302곳, 일부만 온 200곳, 극단적으로 적은 2곳) 지도를 비우지 않고 실패한다
		for (int[] c : new int[][] { { 336, 302 }, { 336, 200 }, { 339, 2 } }) {
			int existing = c[0];
			int received = c[1];
			var store = new FakeStore();
			store.existing = existing;

			assertThatThrownBy(() -> shelterService(shelters(received), store).sync(new SyncPublicDataPlacesCommand("SHELTER")))
				.as("기존 %d곳에 %d곳", existing, received)
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOO_FEW_PLACES));
			assertThat(store.calls).isEmpty();
		}
		// 90% 이상이면 반영한다
		{
			var store = new FakeStore();
			store.existing = 336;

			assertThat(shelterService(shelters(303), store).sync(new SyncPublicDataPlacesCommand("SHELTER")).saved())
				.isEqualTo(303);
			assertThat(store.calls).hasSize(1);
		}
		// 병원·미용은 절반 기준이다
		{
			var store = new FakeStore();
			store.existing = 10;

			var result = sync(service(new LocalDataSnapshot(5, 5, actives(5)), store));

			assertThat(result.saved()).isEqualTo(5);
		}
	}

	@Test
	@DisplayName("#172-S20 페이지가 겹쳐 같은 행이 두 번 와도 관리번호(앞뒤 공백을 지운 값)로 합쳐서 세고, 합친 뒤 고유 수가 totalCount와 같을 때만 반영한다. 원시 건수는 맞아도 겹침 때문에 고유 관리번호가 모자라면 아무것도 반영하지 않고 실패한다")
	void mergesOverlappingPagesBeforeCounting() {
		// 겹친 행을 합친다
		{
			var rows = List.of(active("a"), active("b"), active("b"), active("c"));
			var store = new FakeStore();

			var result = sync(service(new LocalDataSnapshot(3, 3, rows), store));

			assertThat(result.read()).isEqualTo(3);
			assertThat(store.calls.get(0)).extracting(PlaceDraft::sourceId).containsExactly("a", "b", "c");
		}
		// 공백만 다른 관리번호는 하나로 센다
		{
			var store = new FakeStore();

			// 하나로 합치면 고유 수가 1이라 totalCount 2와 다르다. 둘로 세어 통과하면 저장소에 같은 관리번호가 두 번 간다
			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(2, 2, List.of(active("a"), active("a "))), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOTAL_COUNT_MISMATCH));
			assertThat(store.calls).isEmpty();

			var result = sync(service(new LocalDataSnapshot(1, 1, List.of(active("a"), active("a "))), store));

			assertThat(result.read()).isEqualTo(1);
			assertThat(store.calls.get(0)).extracting(PlaceDraft::sourceId).containsExactly("a");
		}
		// 겹침 때문에 고유 관리번호가 모자란다
		{
			var rows = List.of(active("a"), active("b"), active("b"), active("b"));
			var store = new FakeStore();

			assertThatThrownBy(() -> sync(service(new LocalDataSnapshot(4, 4, rows), store)))
				.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
						e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOTAL_COUNT_MISMATCH));
			assertThat(store.calls).isEmpty();
		}
	}

	@Test
	@DisplayName("#172-S22 [동시성] 받는 동안 잠금을 잃었으면 저장하지 않고, 잠금은 그래도 정리한다. 시스템(자동 실행) 요청은 관리자 확인을 하지 않는다")
	void doesNotStoreWhenTheLockWasLost() {
		var locks = new FakeLocks();
		locks.lost = true;
		var store = new FakeStore();
		var admin = new FakeAdmin();
		var service = new SyncPublicDataPlacesService(category -> new LocalDataSnapshot(1, 1, actives(1)),
				() -> null, new StorePlacesPortStub(store), locks, admin);

		assertThatThrownBy(() -> sync(service)).isInstanceOf(PlaceSyncLockLostException.class);

		assertThat(store.calls).isEmpty();
		assertThat(locks.events).containsExactly("acquire HOSPITAL", "release HOSPITAL");
		// 요청한 회원이 없는 실행이라 관리자 확인을 부르지 않는다. 부르면 실제 어댑터에서 자동 실행이 모두 실패한다
		assertThat(admin.checked).isEmpty();
	}

	// 가짜 잠금: 잡고 놓은 순서를 기록한다. available=false면 이미 다른 곳이 돌리는 중이다
	private static class FakeLocks implements PlaceSyncLockPort {

		boolean available = true;

		boolean lost = false;

		final List<String> events = new ArrayList<>();

		@Override
		public Optional<SyncLock> tryAcquire(PlaceCategory category) {
			events.add("acquire " + category);
			if (!available) {
				return Optional.empty();
			}
			return Optional.of(new SyncLock() {
				@Override
				public void requireHeld() {
					if (lost) {
						throw new PlaceSyncLockLostException(new RuntimeException("연결 끊김"));
					}
				}

				@Override
				public void close() {
					events.add("release " + category);
				}
			});
		}

	}

	private static class FakeAdmin implements CheckPlaceSyncAdminPort {

		final List<Long> checked = new ArrayList<>();

		@Override
		public void requireAdmin(Long memberId) {
			checked.add(memberId);
		}

	}

	private static ShelterRecord sameCenter(String id, String closedDays) {
		return new ShelterRecord(id, "망원동물종합병원", "서울특별시 마포구 월드컵로 65 (망원동) 1층", "02-332-0175", "37.554897",
				"126.910835", "10:00", "19:00", closedDays, "2026-01-02");
	}

	@Test
	@DisplayName("#1069 등록번호만 다르고 보이는 정보가 모두 같은 보호센터는 등록번호가 가장 작은 하나만 저장하고 합친 수를 남긴다. 운영 정보가 하나라도 다르면 따로 저장한다")
	void mergesSheltersThatLookIdentical() {
		var store = new FakeStore();
		var rows = List.of(sameCenter("c3", "수요일+일요일"), sameCenter("c1", "수요일+일요일"), shelter("other"),
				sameCenter("c2", "수요일+일요일"), sameCenter("d1", "일요일"));

		var result = shelterService(rows, store).sync(new SyncPublicDataPlacesCommand("SHELTER"));

		assertThat(result.read()).isEqualTo(5);
		assertThat(result.saved()).isEqualTo(3);
		assertThat(result.merged()).isEqualTo(2);
		assertThat(store.calls).singleElement()
			.satisfies(drafts -> assertThat(drafts).extracting(PlaceDraft::sourceId)
				.containsExactlyInAnyOrder("c1", "other", "d1"));
	}

	@Test
	@DisplayName("#1069 [경계] 90% 검사는 기존 장소도 보이는 정보로 합쳐 센다. 중복이 저장된 채로 원본이 그대로 오면 반영하고, 합친 기준으로 실제 장소가 90% 미만이면 막는다")
	void comparesMergedCountsAgainstMergedExisting() {
		List<ShelterRecord> centers = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			centers.add(shelter("s" + i));
		}
		List<ShelterRecord> full = new ArrayList<>(centers);
		full.add(new ShelterRecord("dup0", "센터 s0", "서울특별시 종로구 1", "02-733-9006", "37.57", "126.98", "09:00", "18:00",
				"토요일+일요일", "2026-01-02"));
		full.add(new ShelterRecord("dup1", "센터 s1", "서울특별시 종로구 1", "02-733-9006", "37.57", "126.98", "09:00", "18:00",
				"토요일+일요일", "2026-01-02"));
		// 기존 DB에는 중복을 포함한 10행(합치면 8곳)이 있다
		var store = new FakeStore();
		store.existing = 10;
		store.existingDistinct = 8;

		var result = shelterService(full, store).sync(new SyncPublicDataPlacesCommand("SHELTER"));

		assertThat(result.saved()).isEqualTo(8);
		assertThat(result.merged()).isEqualTo(2);
		assertThat(store.calls).hasSize(1);

		// 실제 장소 하나가 빠진 응답(합치면 7곳, 8곳의 87.5%)은 중복 행이 있어도 막는다
		var missing = new ArrayList<>(full);
		missing.remove(7);
		var guarded = new FakeStore();
		guarded.existing = 10;
		guarded.existingDistinct = 8;

		assertThatThrownBy(() -> shelterService(missing, guarded).sync(new SyncPublicDataPlacesCommand("SHELTER")))
			.isInstanceOfSatisfying(PublicDataSyncFailedException.class,
					e -> assertThat(e.reason()).isEqualTo(PublicDataSyncFailedException.Reason.TOO_FEW_PLACES));
		assertThat(guarded.calls).isEmpty();
	}

	// FakeStore를 StorePlacesPort로 쓰는 얇은 어댑터
	private static class StorePlacesPortStub implements com.pawmento.map.application.port.out.StorePlacesPort {

		private final FakeStore store;

		StorePlacesPortStub(FakeStore store) {
			this.store = store;
		}

		@Override
		public int countByCategory(PlaceCategory category) {
			return store.count(category);
		}

		@Override
		public int countDistinctVisibleByCategory(PlaceCategory category) {
			return store.existingDistinct == null ? store.existing : store.existingDistinct;
		}

		@Override
		public AppliedPlaces replace(PlaceCategory category, List<PlaceDraft> drafts) {
			return store.replace(category, drafts);
		}

	}

}
