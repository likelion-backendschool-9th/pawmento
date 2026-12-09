package com.pawmento.diary.application.service;

import com.pawmento.diary.application.exception.DiaryLocationWriteProofException;
import com.pawmento.diary.application.port.in.IssueDiaryLocationWriteProofUseCase;
import com.pawmento.diary.application.port.out.CheckDiaryPetAccessPort;
import com.pawmento.diary.application.port.out.DiaryLocationWriteProofPort;
import com.pawmento.diary.application.port.out.LoadDiaryFamilyLocationReadPolicyPort;
import com.pawmento.diary.application.port.out.RequireDiaryLocationConsentPort;
import com.pawmento.diary.domain.DiaryLocationIntent;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
class DiaryLocationWriteAuthorization implements IssueDiaryLocationWriteProofUseCase {
  private final LoadDiaryFamilyLocationReadPolicyPort policy;
  private final CheckDiaryPetAccessPort access;
  private final RequireDiaryLocationConsentPort consent;
  private final DiaryLocationWriteProofPort proofs;
  private final Clock clock;

  @Override
  public boolean accountBased() {
    return policy.load().accountBased();
  }

  @Override
  @Transactional
  public Proof issue(Long memberId, Long petId) {
    access.requireAccess(memberId, petId);
    var rule = policy.load();
    if (!rule.accountBased()) return new Proof(false, memberId.toString(), null);
    long revision = consent.revision(memberId);
    int version = requireApprovedConsent(memberId, revision, rule.consentVersion());
    access.requireLockedWriteAccess(memberId, petId);
    var now = clock.instant();
    var token = proofs.issue(memberId, petId, version, revision, UUID.randomUUID(), now,
        now.plus(Duration.ofMinutes(10)));
    return new Proof(true, memberId.toString(), token.toString());
  }

  // 준비 단계에서 외부 주소 조회를 막고, 저장 트랜잭션에서 다시 검증해 회원 행을 커밋까지 잠근다.
  int require(Long memberId, Long petId, long revision, String token) {
    var rule = policy.load();
    if (!rule.accountBased()) {
      consent.requireConsent(memberId, revision);
      return 0;
    }
    int version = requireApprovedConsent(memberId, revision, rule.consentVersion());
    UUID id;
    try {
      id = UUID.fromString(token == null ? "" : token);
    } catch (IllegalArgumentException cause) {
      throw new DiaryLocationWriteProofException();
    }
    if (!id.toString().equals(token)
        || !proofs.valid(memberId, petId, version, revision, id, clock.instant()))
      throw new DiaryLocationWriteProofException();
    return version;
  }

  void store(Long diaryId, DiaryLocationIntent intent, int version, Long revision) {
    if (version > 0 && intent != null && intent.hasCoordinates()) {
      proofs.record(diaryId, version, revision, clock.instant());
    } else {
      proofs.clear(diaryId);
    }
  }

  void locationRecalculatedWithoutProof(Long diaryId, DiaryLocationIntent intent) {
    if (accountBased() && intent.hasCoordinates()) {
      // 개별 사진에서 위치를 지울 때 새 대표 위치가 선택돼도 가족에게 제공할 근거가 생기지 않는다.
      proofs.record(diaryId, 0, 0, clock.instant());
    } else {
      proofs.clear(diaryId);
    }
  }

  private int requireApprovedConsent(Long memberId, long revision, int version) {
    if (version <= 0) throw new DiaryLocationWriteProofException();
    consent.requireCurrentAccountConsent(memberId, revision);
    if (revision <= 0) throw new DiaryLocationWriteProofException();
    return version;
  }
}
