package com.pawmento.pet.adapter.in.web;

import com.pawmento.global.security.LoginMember;
import com.pawmento.pet.application.port.in.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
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

  public record Request(@NotNull @Positive Long petId, @NotNull @PositiveOrZero Long version) {}

  @GetMapping
  ResponseEntity<PetSelectionResult> get(@LoginMember Long memberId) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(read.get(memberId));
  }

  @PutMapping
  ResponseEntity<PetSelectionResult> put(@LoginMember Long memberId, @Valid @RequestBody Request request) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(change.change(
        new ChangePetSelectionCommand(memberId, request.petId(), request.version())));
  }
}
