package com.pawmento.postcard.application.service;

import com.pawmento.postcard.application.port.in.*;
import com.pawmento.postcard.application.port.out.*;
import com.pawmento.postcard.domain.Postcard;
import com.pawmento.postcard.domain.PostcardSourceKind;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class RequestPostcardService implements RequestPostcardUseCase {
  private final LoadPostcardPetPort pets;
  private final List<LoadPostcardSourcePort> sources;
  private final LoadPostcardPolicyPort policies;
  private final CheckPostcardAdminPort admins;
  private final PostcardUsagePort usage;
  private final SavePostcardPort save;
  private final StorePostcardFilePort files;
  private final GeneratePostcardImagePort generator;
  private final Clock clock;
  private final TransactionTemplate transaction;

  @Override
  @Transactional(propagation = Propagation.NEVER)
  public RequestPostcardResult request(RequestPostcardCommand c) {
    Instant receivedAt = clock.instant();
    Postcard.requireConsent(
        c.thirdPartyConsent(), c.overseasTransferConsent(), c.adultConfirmed(), c.consentVersion());
    pets.loadOwned(c.memberId(), c.petId());
    // 형식은 웹 요청이 확인한다.
    var kind = PostcardSourceKind.valueOf(c.sourceKind());
    var adapter = sources.stream().filter(s -> s.kind() == kind).findFirst().orElseThrow();
    var source = adapter.load(c.memberId(), c.petId(), c.sourceId());
    byte[] photo =
        source.photoAssetId() == null
            ? null
            : adapter.photo(c.memberId(), c.petId(), c.sourceId(), source.photoAssetId());
    return transaction.execute(status -> saveRequest(c, kind, source, photo, receivedAt));
  }

  private RequestPostcardResult saveRequest(
      RequestPostcardCommand c,
      PostcardSourceKind kind,
      PostcardSource source,
      byte[] photo,
      Instant receivedAt) {
    var pet = pets.loadOwned(c.memberId(), c.petId());
    var postcard =
        Postcard.request(
            c.petId(),
            c.memberId(),
            pet.name(),
            kind,
            c.sourceId(),
            source.question(),
            source.content(),
            c.note(),
            pet.species(),
            pet.garden(),
            photo != null,
            c.thirdPartyConsent(),
            c.overseasTransferConsent(),
            c.adultConfirmed(),
            c.consentVersion(),
            receivedAt,
            generator.name(),
            receivedAt);
    var today = postcard.getRequestedOn();
    // 전체 횟수 행을 잠그는 시간을 늘리지 않게 잠그기 전에 읽는다.
    var policy = policies.load().forMember(admins.isAdmin(c.memberId()));
    var counts = usage.lock(today, c.memberId());
    policy.requireRoom(counts.memberCount(), counts.totalCount());
    usage.increment(today, c.memberId());
    Long id = save.save(postcard);
    // 실패하면 횟수와 엽서 행을 함께 되돌린다. DB에 키가 남지 않은 복사 사진은 정리 작업이 지운다.
    if (photo != null) {
      save.attachSourcePhoto(id, files.storeSourcePhoto(id, photo));
    }
    return new RequestPostcardResult(id, postcard.getStatus().name());
  }
}
