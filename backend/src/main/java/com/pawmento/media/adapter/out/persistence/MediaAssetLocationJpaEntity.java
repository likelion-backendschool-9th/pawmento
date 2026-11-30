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

  MediaLocationCandidate toDomain() {
    if (!"EXIF".equals(source))
      throw new com.pawmento.media.domain.exception.InvalidMediaStateException();
    return new MediaLocationCandidate(latitude, longitude, consentRevision);
  }

  static MediaAssetLocationJpaEntity from(Long id, MediaLocationCandidate candidate) {
    var row = new MediaAssetLocationJpaEntity();
    row.assetId = id;
    row.latitude = candidate.latitude();
    row.longitude = candidate.longitude();
    row.source = "EXIF";
    row.consentRevision = candidate.consentRevision();
    return row;
  }
}
