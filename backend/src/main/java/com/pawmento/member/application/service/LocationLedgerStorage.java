package com.pawmento.member.application.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;

import com.pawmento.member.application.port.out.LocationLedgerObjectStore;
import com.pawmento.member.application.port.out.LocationLedgerObjectStore.Manifest;

// 공급자별 객체 저장소와 동의·복원 흐름 사이의 저장 계약(#1029-S2·S3).
// 호출자가 순번과 쓰기 경계를 관리하고, 승인된 이벤트 스키마로 인코딩한 바이트를 건넨다.
public final class LocationLedgerStorage {

	private static final int SCHEMA_VERSION = 1;

	private final LocationLedgerObjectStore store;

	public LocationLedgerStorage(LocationLedgerObjectStore store) {
		this.store = store;
	}

	// 같은 체크포인트와 이벤트 바이트로 재시도한다. 이벤트와 manifest가 모두 확인돼야 다음 순번을 반환한다.
	public Checkpoint append(Checkpoint previous, byte[] encodedEvent) {
		requireMatchingCheckpoint(previous);
		long sequence = Math.incrementExact(previous.sequence());
		byte[] payload = encodedEvent.clone();
		Manifest manifest = new Manifest(SCHEMA_VERSION, sequence, previous.manifestChecksum(), checksum(payload));

		// 이미 manifest가 있는 순번은 재시도에서 확인만 한다. 이벤트가 사라진 순번에 새 데이터를 쓰지 않는다.
		var existing = store.findManifest(sequence);
		if (existing.isPresent()) {
			if (!manifest.equals(existing.get())
					|| !Arrays.equals(payload, store.findEvent(sequence).orElseThrow(LocationLedgerStorage::incomplete))) {
				throw incomplete();
			}
			return confirm(manifest);
		}

		if (store.latestConfirmedSequence() >= sequence || store.latestObservedSequence() > sequence) {
			throw incomplete();
		}
		if (!store.createEvent(sequence, payload)
				&& !Arrays.equals(payload, store.findEvent(sequence).orElseThrow(LocationLedgerStorage::incomplete))) {
			throw incomplete();
		}
		if (!store.createManifest(manifest)
				&& !manifest.equals(store.findManifest(sequence).orElseThrow(LocationLedgerStorage::incomplete))) {
			throw incomplete();
		}
		return confirm(manifest);
	}

	// 검증된 이전 체크포인트부터 객체의 연속성과 무결성을 확인한다.
	// 파기 완료나 공개 재개는 호출자가 별도의 복원 경계에서 판정한다.
	public Checkpoint verifyAfter(Checkpoint previous) {
		requireMatchingCheckpoint(previous);
		long latest = store.latestConfirmedSequence();
		if (latest < previous.sequence() || store.latestObservedSequence() != latest) {
			throw incomplete();
		}
		Checkpoint verified = previous;
		while (verified.sequence() < latest) {
			long sequence = verified.sequence() + 1;
			Manifest manifest = loadManifest(sequence);
			byte[] event = store.findEvent(sequence).orElseThrow(LocationLedgerStorage::incomplete);
			if (!verified.manifestChecksum().equals(manifest.previousManifestChecksum())
					|| !checksum(event).equals(manifest.eventChecksum())) {
				throw incomplete();
			}
			verified = checkpoint(manifest);
		}
		if (store.latestConfirmedSequence() != latest || store.latestObservedSequence() != latest) {
			throw incomplete();
		}
		return verified;
	}

	private Checkpoint confirm(Manifest manifest) {
		long sequence = manifest.sequence();
		long confirmed = store.latestConfirmedSequence();
		if (confirmed < sequence) {
			if (confirmed != sequence - 1) {
				throw incomplete();
			}
			if (!store.advanceConfirmedSequence(confirmed) && store.latestConfirmedSequence() < sequence) {
				throw incomplete();
			}
		}
		return checkpoint(manifest);
	}

	private void requireMatchingCheckpoint(Checkpoint checkpoint) {
		if (checkpoint.sequence() == 0) {
			return;
		}
		Manifest manifest = loadManifest(checkpoint.sequence());
		byte[] event = store.findEvent(checkpoint.sequence()).orElseThrow(LocationLedgerStorage::incomplete);
		if (!checkpoint.equals(checkpoint(manifest)) || !checksum(event).equals(manifest.eventChecksum())
				|| store.latestConfirmedSequence() < checkpoint.sequence()) {
			throw incomplete();
		}
	}

	private Manifest loadManifest(long sequence) {
		return store.findManifest(sequence)
			.filter(manifest -> manifest.schemaVersion() == SCHEMA_VERSION && manifest.sequence() == sequence)
			.orElseThrow(LocationLedgerStorage::incomplete);
	}

	private static Checkpoint checkpoint(Manifest manifest) {
		String canonical = manifest.schemaVersion() + "\n" + manifest.sequence() + "\n"
				+ manifest.previousManifestChecksum() + "\n" + manifest.eventChecksum();
		return new Checkpoint(manifest.sequence(), checksum(canonical.getBytes(StandardCharsets.UTF_8)));
	}

	private static String checksum(byte[] payload) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload));
		}
		catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256을 사용할 수 없습니다.", e);
		}
	}

	private static IllegalStateException incomplete() {
		return new IllegalStateException("위치 철회 저널의 일관성을 확인할 수 없습니다.");
	}

	// 저널 객체를 확인한 순번이다. 업무 DB의 적용 완료 체크포인트는 복원 절차에서 따로 확정한다.
	public record Checkpoint(long sequence, String manifestChecksum) {

		public Checkpoint {
			Objects.requireNonNull(manifestChecksum);
			if (sequence < 0 || (sequence == 0 && !manifestChecksum.isEmpty())
					|| (sequence > 0 && !manifestChecksum.matches("[0-9a-f]{64}"))) {
				throw new IllegalArgumentException("위치 철회 저널 체크포인트가 올바르지 않습니다.");
			}
		}

		public static Checkpoint start() {
			return new Checkpoint(0, "");
		}
	}
}
