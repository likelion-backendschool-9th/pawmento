package com.pawmento.diary.application.port.out;

import com.pawmento.diary.application.port.in.DiaryLocationSharePreview.Recipient;
import java.util.List;

public interface LoadDiaryLocationShareRecipientsPort {
  List<Recipient> recipients(Long memberId, Long petId);
}
