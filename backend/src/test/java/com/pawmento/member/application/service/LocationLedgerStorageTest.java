package com.pawmento.member.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.pawmento.member.application.port.out.LocationLedgerObjectStore;
import com.pawmento.member.application.service.LocationLedgerStorage.Checkpoint;

class LocationLedgerStorageTest {

	private final MemoryStore store = new MemoryStore();
	private final LocationLedgerStorage ledger = new LocationLedgerStorage(store);

	@Test
	@DisplayName("#1029-S2 [장애] 이벤트·manifest 기록이나 최종 순번 확정 응답이 유실되면 같은 순번으로 재시도해 원본 하나를 확인한다")
	void continuesAfterLostWriteResponse() {
		for (Fault fault : new Fault[] {Fault.EVENT_RESPONSE_LOST, Fault.MANIFEST_RESPONSE_LOST, Fault.CONFIRM_RESPONSE_LOST}) {
			Checkpoint previous = ledger.verifyAfter(Checkpoint.start());
			byte[] payload = bytes(fault.name());
			store.fault = fault;

			assertThatThrownBy(() -> ledger.append(previous, payload)).isInstanceOf(StoreUnavailable.class);
			if (fault != Fault.CONFIRM_RESPONSE_LOST) {
				assertThatThrownBy(() -> ledger.verifyAfter(previous)).isInstanceOf(IllegalStateException.class);
			}

			Checkpoint appended = ledger.append(previous, payload);
			assertThat(ledger.append(previous, payload)).isEqualTo(appended);
			assertThat(ledger.verifyAfter(previous)).isEqualTo(appended);
			assertThat(appended.sequence()).isEqualTo(previous.sequence() + 1);
		}
		assertThat(store.events).hasSize(3);
		assertThat(store.manifests).hasSize(3);
		assertThat(store.confirmed).isEqualTo(3);
	}

	@Test
	@DisplayName("#1029-S2 같은 순번에 다른 이벤트가 오거나 같은 이벤트의 manifest가 일치하지 않으면 덮어쓰지 않는다")
	void rejectsCollidingObject() {
		byte[] original = bytes("철회 준비");
		Checkpoint previous = Checkpoint.start();
		Checkpoint written = ledger.append(previous, original);
		assertThatThrownBy(() -> ledger.append(previous, bytes("다른 철회 준비")))
			.isInstanceOf(IllegalStateException.class);
		assertThat(ledger.verifyAfter(previous)).isEqualTo(written);
		assertThat(store.events.get(1L)).isEqualTo(original);

		var mismatched = new LocationLedgerObjectStore.Manifest(1, 1, "", "잘못된 체크섬");
		store.manifests.put(1L, mismatched);
		assertThatThrownBy(() -> ledger.append(previous, original)).isInstanceOf(IllegalStateException.class);
		assertThat(store.manifests.get(1L)).isEqualTo(mismatched);

		store.events.remove(1L);
		assertThatThrownBy(() -> ledger.append(previous, original)).isInstanceOf(IllegalStateException.class);
		assertThat(store.events).isEmpty();
	}

	@Test
	@DisplayName("#1029-S3 순번·manifest 누락이나 체크섬·연결 불일치가 있으면 검증된 체크포인트를 반환하지 않는다")
	void rejectsIncompleteOrAlteredHistory() {
		Checkpoint start = Checkpoint.start();
		Checkpoint first = ledger.append(start, bytes("철회 준비"));
		Checkpoint second = ledger.append(first, bytes("철회 확정"));
		assertThat(ledger.verifyAfter(start)).isEqualTo(second);
		assertThat(ledger.verifyAfter(first)).isEqualTo(second);

		var lostEvent = store.events.remove(2L);
		var lostManifest = store.manifests.remove(2L);
		assertThatThrownBy(() -> ledger.verifyAfter(first)).as("마지막 확정 이벤트와 manifest 동시 유실")
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> ledger.append(first, lostEvent)).as("유실된 확정 순번에 덮어쓰기 금지")
			.isInstanceOf(IllegalStateException.class);
		store.events.put(2L, lostEvent);
		store.manifests.put(2L, lostManifest);

		byte[] anchorEvent = store.events.remove(1L);
		assertThatThrownBy(() -> ledger.verifyAfter(first)).as("체크포인트 본문 누락")
			.isInstanceOf(IllegalStateException.class);
		store.events.put(1L, anchorEvent);

		// 다음 순번에 기존 객체가 없어야 체크포인트 본문 검사만으로 실패하는지 확인할 수 있다.
		store.events.put(second.sequence(), bytes("훼손된 마지막 체크포인트"));
		assertThatThrownBy(() -> ledger.append(second, bytes("새 이벤트"))).as("마지막 체크포인트 본문 변조")
			.isInstanceOf(IllegalStateException.class);
		assertThat(store.events).doesNotContainKey(3L);
		assertThat(store.manifests).doesNotContainKey(3L);
		assertThat(store.confirmed).isEqualTo(second.sequence());
		store.events.put(second.sequence(), lostEvent);

		var secondManifest = store.manifests.remove(2L);
		assertThatThrownBy(() -> ledger.verifyAfter(first)).as("manifest 누락").isInstanceOf(IllegalStateException.class);
		store.manifests.put(2L, secondManifest);
		var firstEvent = store.events.remove(1L);
		assertThatThrownBy(() -> ledger.verifyAfter(start)).as("중간 이벤트 누락").isInstanceOf(IllegalStateException.class);
		var firstManifest = store.manifests.remove(1L);
		assertThatThrownBy(() -> ledger.append(start, firstEvent)).as("뒤 순번이 있는 빈 구간")
			.isInstanceOf(IllegalStateException.class);
		assertThat(store.events).doesNotContainKey(1L);
		store.manifests.put(1L, firstManifest);
		store.events.put(1L, firstEvent);
		store.manifests.put(2L, new LocationLedgerObjectStore.Manifest(1, 2, "", secondManifest.eventChecksum()));
		assertThatThrownBy(() -> ledger.verifyAfter(first)).as("manifest 연결 불일치")
			.isInstanceOf(IllegalStateException.class);
		store.manifests.put(2L, secondManifest);
		store.events.put(2L, bytes("훼손된 이벤트"));
		assertThatThrownBy(() -> ledger.verifyAfter(first)).as("이벤트 체크섬 불일치")
			.isInstanceOf(IllegalStateException.class);
		assertThatThrownBy(() -> ledger.verifyAfter(new Checkpoint(1, second.manifestChecksum())))
			.as("체크포인트 불일치").isInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("#1029-S3 [외부] 쓰기나 최신 순번 조회가 실패하면 성공으로 바꾸지 않는다")
	void propagatesStoreFailure() {
		Checkpoint start = Checkpoint.start();
		store.fault = Fault.EVENT_WRITE_FAILED;
		assertThatThrownBy(() -> ledger.append(start, bytes("철회 준비"))).isInstanceOf(StoreUnavailable.class);
		assertThat(store.events).isEmpty();
		assertThat(store.manifests).isEmpty();

		store.fault = Fault.LIST_FAILED;
		assertThatThrownBy(() -> ledger.verifyAfter(start)).isInstanceOf(StoreUnavailable.class);

		store.fault = Fault.CONFIRMED_READ_FAILED;
		assertThatThrownBy(() -> ledger.verifyAfter(start)).isInstanceOf(StoreUnavailable.class);
	}

	private static byte[] bytes(String value) {
		return value.getBytes(StandardCharsets.UTF_8);
	}

	private enum Fault {
		EVENT_WRITE_FAILED, EVENT_RESPONSE_LOST, MANIFEST_RESPONSE_LOST, CONFIRM_RESPONSE_LOST, LIST_FAILED,
		CONFIRMED_READ_FAILED
	}

	private static final class StoreUnavailable extends RuntimeException {}

	private static final class MemoryStore implements LocationLedgerObjectStore {

		private final Map<Long, byte[]> events = new HashMap<>();
		private final Map<Long, Manifest> manifests = new HashMap<>();
		private Fault fault;
		private long confirmed;

		@Override
		public long latestObservedSequence() {
			failIf(Fault.LIST_FAILED);
			return Stream.concat(events.keySet().stream(), manifests.keySet().stream())
				.mapToLong(Long::longValue)
				.max()
				.orElse(0);
		}

		@Override
		public long latestConfirmedSequence() {
			failIf(Fault.CONFIRMED_READ_FAILED);
			return confirmed;
		}

		@Override
		public boolean advanceConfirmedSequence(long previousSequence) {
			if (confirmed != previousSequence) {
				return false;
			}
			confirmed++;
			failIf(Fault.CONFIRM_RESPONSE_LOST);
			return true;
		}

		@Override
		public Optional<byte[]> findEvent(long sequence) {
			return Optional.ofNullable(events.get(sequence)).map(byte[]::clone);
		}

		@Override
		public Optional<Manifest> findManifest(long sequence) {
			return Optional.ofNullable(manifests.get(sequence));
		}

		@Override
		public boolean createEvent(long sequence, byte[] payload) {
			failIf(Fault.EVENT_WRITE_FAILED);
			boolean created = events.putIfAbsent(sequence, payload.clone()) == null;
			failIf(Fault.EVENT_RESPONSE_LOST);
			return created;
		}

		@Override
		public boolean createManifest(Manifest manifest) {
			boolean created = manifests.putIfAbsent(manifest.sequence(), manifest) == null;
			failIf(Fault.MANIFEST_RESPONSE_LOST);
			return created;
		}

		private void failIf(Fault expected) {
			if (fault == expected) {
				fault = null;
				throw new StoreUnavailable();
			}
		}
	}
}
