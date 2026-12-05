package com.pawmento.garden.adapter.in.web;

import com.pawmento.garden.application.port.in.GetRandomGardenMemoryQuery;
import com.pawmento.garden.application.port.in.GetRandomGardenMemoryUseCase;
import com.pawmento.global.security.LoginMember;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/garden/memories")
@RequiredArgsConstructor
public class GardenMemoryController {
  private final GetRandomGardenMemoryUseCase random;

  // 실제 경로는 GET /api/v1/garden/memories/random이다. 정원 나비를 누를 때 부른다 (#692-R4)
  @GetMapping("/random")
  GardenMemoryResponse random(
      @LoginMember Long memberId, @Valid GetRandomGardenMemoryRequest request) {
    return GardenMemoryResponse.from(
        request.petId(),
        random.get(
            new GetRandomGardenMemoryQuery(
                memberId, request.petId(), request.excludeType(), request.excludeId())));
  }
}
