package com.pawmento.postcard.adapter.out.persistence;

import com.pawmento.postcard.domain.Postcard;
import com.pawmento.postcard.domain.PostcardSourceKind;
import com.pawmento.postcard.domain.PostcardStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import lombok.*;
import org.hibernate.annotations.ColumnDefault;

@Entity
@Table(name = "postcards")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PostcardJpaEntity {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @Column(nullable = false)
  private Long petId;

  @Column(nullable = false)
  private Long ownerMemberId;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 32)
  private PostcardSourceKind sourceKind;

  @Column(nullable = false)
  private Long sourceId;

  @Column(length = 300)
  private String sourceQuestion;

  @Column(nullable = false, length = Postcard.MAX_CONTENT)
  private String sourceContent;

  @Column(length = Postcard.MAX_NOTE)
  private String sourceNote;

  @Column(nullable = false, length = 16)
  private String sourcePetSpecies;

  @Column(length = 64)
  private String sourcePhotoKey;

  private Integer consentVersion;

  private Instant consentedAt;

  // #157 때 만든 행에는 이 열이 없다. ddl-auto update는 행이 있는 테이블에 기본값 없는 NOT NULL 열을
  // 더하지 못하므로, 기존 행을 채울 기본값을 둔다. 그때는 가짜 생성기만 있었다.
  @Column(nullable = false, length = 32)
  @ColumnDefault("'fake'")
  private String generator;

  @Column(nullable = false, length = 120)
  private String title;

  @Column(nullable = false, length = Postcard.MAX_NOTE)
  private String text;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 16)
  private PostcardStatus status;

  @Column(length = 200)
  private String errorMessage;

  @Column(length = 64)
  private String imageKey;

  @Column(length = 32)
  private String imageContentType;

  @Column(nullable = false)
  private LocalDate requestedOn;

  @Column(nullable = false)
  private Instant createdAt;

  private Instant processingStartedAt;

  private Instant completedAt;

  static PostcardJpaEntity from(Postcard p) {
    var row = new PostcardJpaEntity();
    row.id = p.getId();
    row.petId = p.getPetId();
    row.ownerMemberId = p.getOwnerMemberId();
    row.sourceKind = p.getSourceKind();
    row.sourceId = p.getSourceId();
    row.sourceQuestion = p.getSourceQuestion();
    row.sourceContent = p.getSourceContent();
    row.sourceNote = p.getSourceNote();
    row.sourcePetSpecies = p.getSourcePetSpecies();
    row.sourcePhotoKey = p.getSourcePhotoKey();
    row.consentVersion = p.getConsentVersion();
    row.consentedAt = p.getConsentedAt();
    row.generator = p.getGenerator();
    row.title = p.getTitle();
    row.text = p.getText();
    row.status = p.getStatus();
    row.errorMessage = p.getErrorMessage();
    row.imageKey = p.getImageKey();
    row.imageContentType = p.getImageContentType();
    row.requestedOn = p.getRequestedOn();
    row.createdAt = p.getCreatedAt();
    row.processingStartedAt = p.getProcessingStartedAt();
    row.completedAt = p.getCompletedAt();
    return row;
  }

  Postcard toDomain() {
    return Postcard.restore(
        id,
        petId,
        ownerMemberId,
        sourceKind,
        sourceId,
        sourceQuestion,
        sourceContent,
        sourceNote,
        sourcePetSpecies,
        sourcePhotoKey,
        consentVersion,
        consentedAt,
        generator,
        title,
        text,
        status,
        errorMessage,
        imageKey,
        imageContentType,
        requestedOn,
        createdAt,
        processingStartedAt,
        completedAt);
  }
}
