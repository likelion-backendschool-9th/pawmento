package com.pawmento.pet.adapter.in.web;

import com.pawmento.global.security.LoginMember;
import com.pawmento.pet.application.port.in.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/pets/selection")
@RequiredArgsConstructor
public class PetSelectionController {
  private final GetPetSelectionUseCase read;
  private final ChangePetSelectionUseCase change;

  @GetMapping
  ResponseEntity<PetSelectionResponse> get(@LoginMember Long memberId) {
    return noStore(read.get(new GetPetSelectionQuery(memberId)));
  }

  @PutMapping
  ResponseEntity<PetSelectionResponse> put(@LoginMember Long memberId,
      @Valid @RequestBody ChangePetSelectionRequest request) {
    return noStore(change.change(new ChangePetSelectionCommand(memberId, request.petId(), request.version())));
  }

  private ResponseEntity<PetSelectionResponse> noStore(GetPetSelectionResult result) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(PetSelectionResponse.from(result));
  }
}
