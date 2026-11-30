package com.pawmento.media.application.port.in;

import java.util.List;

public interface GetMediaLocationCandidatesUseCase {
  List<MediaPhotoLocation> get(GetMediaLocationCandidatesQuery query);
}
