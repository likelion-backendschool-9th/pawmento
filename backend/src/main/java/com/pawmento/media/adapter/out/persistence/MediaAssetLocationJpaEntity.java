package com.pawmento.media.adapter.out.persistence;

import com.pawmento.media.domain.MediaLocationCandidate;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "media_asset_location")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
class MediaAssetLocationJpaEntity {
  @Id private Long assetId;

  @Column(nullable = false)
  private double latitude;

  @Column(nullable = false)
  private double longitude;

  @Column(nullable = false, length = 16)
  private String source;

  @Column(nullable = false)
  private long consentRevision;

  // 후보 조회 때 찾아 둔 대표 좌표의 주소. 후보와 같은 행이라 철회·자산 삭제 때 함께 지워진다 (#678-R3)
  @Column(length = MediaLocationCandidate.MAX_PLACE_NAME_LENGTH)
  private String placeName;

  MediaLocationCandidate toDomain() {
    if (!"EXIF".equals(source))
      throw new com.pawmento.media.domain.exception.InvalidMediaStateException();
    return new MediaLocationCandidate(latitude, longitude, consentRevision, placeName);
  }

  static MediaAssetLocationJpaEntity from(Long id, MediaLocationCandidate candidate) {
    var row = new MediaAssetLocationJpaEntity();
    row.assetId = id;
    row.latitude = candidate.latitude();
    row.longitude = candidate.longitude();
    row.source = "EXIF";
    row.consentRevision = candidate.consentRevision();
    row.placeName = candidate.placeName();
    return row;
  }
}
