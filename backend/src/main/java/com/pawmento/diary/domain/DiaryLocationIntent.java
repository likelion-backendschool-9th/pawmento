package com.pawmento.diary.domain;

import com.pawmento.diary.domain.exception.InvalidDiaryLocationIntentException;

/**
 * 일기가 보관할 위치 의도. 지도 핀 엔티티와 독립적이며 수동·사진 GPS·해제를 다룬다. 요청에서 location을 생략한 상태는 이 값의 NONE과 다르며 호출
 * 계층에서 구분한다.
 */
public record DiaryLocationIntent(
    Mode mode,
    Double latitude,
    Double longitude,
    String placeName,
    Long sourceAssetId,
    Long consentRevision) {
  public enum Mode {
    NONE,
    MANUAL,
    AUTO
  }

  public DiaryLocationIntent(Mode mode, Double latitude, Double longitude, String placeName) {
    this(mode, latitude, longitude, placeName, null, null);
  }

  public DiaryLocationIntent {
    if (mode == null) throw new InvalidDiaryLocationIntentException("위치 모드를 확인해 주세요.");
    if (mode != Mode.AUTO && (sourceAssetId != null || consentRevision != null))
      throw new InvalidDiaryLocationIntentException("사진 출처는 자동 위치에만 사용할 수 있어요.");
    if (mode == Mode.AUTO && latitude == null && longitude == null) {
      if (placeName != null || sourceAssetId != null || consentRevision != null)
        throw new InvalidDiaryLocationIntentException("좌표 없는 자동 위치의 출처를 확인해 주세요.");
    } else if (mode == Mode.NONE) {
      if (latitude != null || longitude != null || placeName != null)
        throw new InvalidDiaryLocationIntentException("위치 해제에는 좌표와 장소명을 지정할 수 없어요.");
    } else {
      if (mode == Mode.AUTO
          && (sourceAssetId == null
              || sourceAssetId <= 0
              || consentRevision == null
              || consentRevision <= 0))
        throw new InvalidDiaryLocationIntentException("자동 위치의 사진 출처를 확인해 주세요.");
      requireCoordinate(latitude, 90, "위도");
      requireCoordinate(longitude, 180, "경도");
      // PostgreSQL double precision에 그대로 전달한다. 소수 반올림 없이 0의 부호만 통일한다.
      latitude = latitude == 0.0 ? 0.0 : latitude;
      longitude = longitude == 0.0 ? 0.0 : longitude;
      placeName = placeName == null ? null : placeName.strip();
      if (placeName != null && placeName.isEmpty()) placeName = null;
      if (placeName != null && placeName.length() > 255)
        throw new InvalidDiaryLocationIntentException("장소 이름은 255자 이하여야 해요.");
    }
  }

  public static DiaryLocationIntent none() {
    return new DiaryLocationIntent(Mode.NONE, null, null, null);
  }

  public static DiaryLocationIntent manual(Double latitude, Double longitude, String placeName) {
    return new DiaryLocationIntent(Mode.MANUAL, latitude, longitude, placeName);
  }

  public static DiaryLocationIntent automatic(
      Double latitude, Double longitude, String name, Long asset, Long revision) {
    return new DiaryLocationIntent(Mode.AUTO, latitude, longitude, name, asset, revision);
  }

  public boolean hasCoordinates() {
    return latitude != null;
  }

  @Override
  public String toString() {
    return "DiaryLocationIntent[mode=" + mode + ", REDACTED]";
  }

  private static void requireCoordinate(Double coordinate, int maximum, String name) {
    if (coordinate == null || !Double.isFinite(coordinate) || Math.abs(coordinate) > maximum)
      throw new InvalidDiaryLocationIntentException(name + " 값을 확인해 주세요.");
  }
}
