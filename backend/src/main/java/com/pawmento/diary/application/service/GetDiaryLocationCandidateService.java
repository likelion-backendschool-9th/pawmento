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
@Service
@RequiredArgsConstructor
public class GetDiaryLocationCandidateService implements GetDiaryLocationCandidateUseCase {
  // 일기 위치 이름의 저장 한도(DiaryLocationIntent). 넘는 주소는 보관하지 않는다
  private static final int MAX_PLACE_NAME_LENGTH = 255;

  private final DiaryLocationCandidateReader reader;
  private final CheckDiaryAddressLookupPort lookup;
  private final LocationDisclosureGatePort gate;
  private final DiaryMapPort map;
  private final RecordDiaryLocationUsagePort usage;
  private final SaveDiaryPhotoAddressPort addresses;

  @Override
  @Transactional(propagation = Propagation.NEVER)
  public DiaryLocationCandidateResult get(GetDiaryLocationCandidateQuery q) {
    var value = reader.select(q);
    if (!lookup.enabled()) return result(value, false, null);
    if (!value.hasCoordinates() || value.placeName() != null)
      return result(value, true, value.placeName());
    return result(value, true, gate.execute(q.petId(), () -> address(q.memberId(), value)));
  }

  // 저장 때 주소 조회와 같은 게이트 안에서 동의를 다시 확인한 뒤 보낸다. 확인자료는 보내기 전에 따로 커밋한다
  private String address(Long memberId, DiaryLocationIntent value) {
    if (!lookup.consented(memberId)) return null;
    usage.recordPhotoAddressLookup(memberId);
    var name = map.resolveAddress(value.latitude(), value.longitude()).orElse(null);
    gate.requireHealthy();
    if (name == null || name.isBlank() || name.length() > MAX_PLACE_NAME_LENGTH) return null;
    addresses.saveAddress(value.sourceAssetId(), value.consentRevision(), name);
    return name;
  }

  private static DiaryLocationCandidateResult result(
      DiaryLocationIntent value, boolean addressLookup, String placeName) {
    return new DiaryLocationCandidateResult(
        value.sourceAssetId(), value.latitude(), value.longitude(), addressLookup, placeName);
  }
}
