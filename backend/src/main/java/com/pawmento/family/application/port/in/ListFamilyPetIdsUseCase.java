package com.pawmento.family.application.port.in;

import java.util.List;

/** 다른 도메인이 현재 가족 관계의 ID만 읽는 공개 계약. */
public interface ListFamilyPetIdsUseCase {
    List<Long> list(ListFamilyPetIdsQuery query);
}
