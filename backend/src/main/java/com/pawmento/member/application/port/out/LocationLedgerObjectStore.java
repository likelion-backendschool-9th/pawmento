package com.pawmento.member.application.port.out;

import java.util.Optional;

public interface LocationLedgerObjectStore {

	// 두 종류의 객체에서 발견한 가장 높은 순번이다. manifest가 없는 이벤트도 포함한다.
	// 목록이 불완전하거나 조회에 실패하면 예외를 던진다. 빈 저장소의 순번은 0이다.
	long latestObservedSequence();

	Optional<byte[]> findEvent(long sequence);

	Optional<Manifest> findManifest(long sequence);

	// 원자적으로 없는 객체만 생성한다. false는 같은 순번의 객체가 이미 있었음을 뜻한다.
	// 결과를 알 수 없는 장애는 예외로 전파하고 기존 객체는 덮어쓰지 않는다.
	boolean createEvent(long sequence, byte[] payload);

	boolean createManifest(Manifest manifest);

	record Manifest(int schemaVersion, long sequence, String previousManifestChecksum, String eventChecksum) {}
}
