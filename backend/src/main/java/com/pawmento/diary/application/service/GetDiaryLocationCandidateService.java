package com.pawmento.diary.application.service;

import com.pawmento.diary.application.port.in.*;
import com.pawmento.diary.application.port.out.*;
import com.pawmento.diary.domain.DiaryLocationIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 사진 후보와 그 주소를 돌려준다. 주소는 자산마다 한 번만 네이버에 묻고 후보와 함께 보관한다.
// 주소 조회 스위치가 꺼져 있거나 회원의 지금 위치 동의가 없으면 네이버에 보내지 않는다 (#678-R3·R9)
// 동의가 없으면 이미 보관한 주소도 돌려주지 않는다(계획의 후보 조회와 주소 절)
@Service
@RequiredArgsConstructor
public class GetDiaryLocationCandidateService implements GetDiaryLocationCandidateUseCase {
  private final DiaryLocationCandidateReader reader;
  private final CheckDiaryAddressLookupPort lookup;
  private final LocationDisclosureGatePort gate;
  private final DiaryMapPort map;
  private final RecordDiaryLocationUsagePort usage;
  private final SaveDiaryPhotoAddressPort addresses;
  private final RequireDiaryLocationConsentPort consent;
  private final LockDiaryMemberLocationPort memberGate;

  @Override
  @Transactional(propagation = Propagation.NEVER)
  public DiaryLocationCandidateResult get(GetDiaryLocationCandidateQuery q) {
    // 동의 확인 스위치가 켜져 있으면 미동의 회원은 후보를 읽기 전에 403이다. 외부 요청도 없다 (#678-S2)
    // 스위치가 꺼진 동안에는 세대를 읽지 않아 후보 조회마다 회원 조회가 늘지 않는다 (#847 리뷰)
    if (consent.enabled()) consent.requireConsent(q.memberId(), consent.revision(q.memberId()));
    var value = reader.select(q);
    if (!lookup.enabled()) return result(value, false, null);
    if (!value.hasCoordinates()) return result(value, true, value.placeName());
    if (value.placeName() != null)
      return result(value, true, lookup.consented(q.memberId()) ? value.placeName() : null);
    // 네이버에 보내고 주소를 보관하는 경로만 회원 위치 게이트 → 반려동물 게이트 순서로 잡는다 (#597 경합 6, #776)
    return result(
        value,
        true,
        memberGate.execute(
            q.memberId(),
            () -> {
              long revision = consent.revision(q.memberId());
              return gate.execute(q.petId(), () -> address(q.memberId(), revision, value));
            }));
  }

  // 저장 때 주소 조회와 같은 게이트 안에서 동의를 다시 확인한 뒤 보낸다. 확인자료는 보내기 전에 따로 커밋한다.
  // 게이트 안에서 읽은 세대가 그대로인지도 보내기 직전에 본다. 철회가 먼저 수락됐으면 네이버 요청 0회다 (#597 경합 7, #776)
  // 빈 값·길이 초과는 map의 주소 조회가 거르고, 보관 한도는 media가 확인한다
  private String address(Long memberId, long revision, DiaryLocationIntent value) {
    if (!lookup.consented(memberId)) return null;
    consent.requireConsent(memberId, revision);
    usage.recordAddressLookup(memberId, true);
    var name = map.resolveAddress(value.latitude(), value.longitude()).orElse(null);
    gate.requireHealthy();
    if (name == null) return null;
    addresses.saveAddress(value.sourceAssetId(), value.consentRevision(), name);
    return name;
  }

  private static DiaryLocationCandidateResult result(
      DiaryLocationIntent value, boolean addressLookup, String placeName) {
    return new DiaryLocationCandidateResult(
        value.sourceAssetId(), value.latitude(), value.longitude(), addressLookup, placeName);
  }
}
