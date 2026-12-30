/*
 * Profit Basetool - squadron-management web app.
 * Copyright (C) 2026 Lucas Greuloch
 *
 * SPDX-License-Identifier: GPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package de.greluc.krt.profit.basetool.backend.blueprint.internal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditService;
import de.greluc.krt.profit.basetool.backend.audit.api.BlueprintAuditEventType;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintOutputCategory;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintCreateRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrection;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkerDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.exchange.api.IngestGatewayProperties;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientDirectory;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository;
import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeClientRepository.ExchangeClientDisplayName;
import de.greluc.krt.profit.basetool.backend.exchange.internal.KnownExchangeClients;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.notification.api.NotificationEventType;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.notification.api.events.NoticeEvent;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** Unit tests for {@link PersonalBlueprintService}. */
@ExtendWith(MockitoExtension.class)
class PersonalBlueprintServiceTest {

  private static final UUID SUB = UUID.fromString("0e000001-0000-4000-8000-000000000001");

  /** A second member, and the admin endpoints' path-addressed target. */
  private static final UUID OTHER_USER = UUID.fromString("0e000002-0000-4000-8000-000000000002");

  private static final UUID TARGET = UUID.fromString("0e000003-0000-4000-8000-000000000003");

  @Mock private PersonalBlueprintRepository repository;
  @Mock private PersonalBlueprintMapper mapper;
  @Mock private BlueprintProductService blueprintProductService;
  @Mock private BlueprintProductCorrections productCorrections;
  @Mock private GameItemRepository gameItemRepository;
  @Mock private DefaultBlueprintKeyService defaultBlueprintKeyService;
  @Mock private AuditService auditService;
  @Mock private ApplicationEventPublisher eventPublisher;
  @Mock private UserService userService;
  @Mock private ExchangeClientRepository exchangeClientRepository;

  private PersonalBlueprintService service;

  @BeforeEach
  void setUp() {
    service =
        new PersonalBlueprintService(
            repository,
            mapper,
            blueprintProductService,
            productCorrections,
            gameItemRepository,
            defaultBlueprintKeyService,
            auditService,
            new ExchangeClientDirectory(
                new IngestGatewayProperties(List.of()),
                new KnownExchangeClients(exchangeClientRepository)),
            eventPublisher,
            userService);
    org.mockito.Mockito.lenient().when(userService.currentActor()).thenReturn(ADMIN_ACTOR);
  }

  private static PersonalBlueprintResponse sampleResponse() {
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    return new PersonalBlueprintResponse(
        UUID.randomUUID(),
        "k",
        "Name",
        null,
        BlueprintOutputCategory.OTHER,
        null,
        null,
        true,
        0L,
        now,
        now,
        null,
        null,
        null);
  }

  @Test
  void listOwn_blankQuery_usesUnfilteredOwnerLookup() {
    PersonalBlueprint entity = PersonalBlueprint.builder().productKey("k").build();
    when(repository.findAllByOwnerUserId(eq(SUB), any()))
        .thenReturn(new PageImpl<>(List.of(entity)));
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    var page = service.listOwn(SUB, "  ", PageRequest.of(0, 10));

    assertEquals(1, page.getTotalElements());
    verify(repository).findAllByOwnerUserId(eq(SUB), any());
  }

  @Test
  void starterWithoutCatalogueLinkKeepsItsKnownCategory() {
    PersonalBlueprint entity =
        PersonalBlueprint.builder().productKey("p4-ar rifle").productName("P4-AR Rifle").build();
    when(repository.findAllByOwnerUserId(eq(SUB), any()))
        .thenReturn(new PageImpl<>(List.of(entity)));
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.listOwn(SUB, null, PageRequest.of(0, 10));

    verify(mapper).toResponse(eq(entity), anyBoolean(), any(), eq(BlueprintOutputCategory.WEAPONS));
  }

  @Test
  void listOwn_withQuery_usesNameContainsFilter() {
    when(repository.findAllByOwnerUserIdAndProductNameContainingIgnoreCase(
            eq(SUB), eq("arc"), any()))
        .thenReturn(new PageImpl<>(List.of()));

    service.listOwn(SUB, " arc ", PageRequest.of(0, 10));

    verify(repository)
        .findAllByOwnerUserIdAndProductNameContainingIgnoreCase(eq(SUB), eq("arc"), any());
  }

  @Test
  void listOwn_namesEverySourceClientWithOneRegistryLookup() {
    PersonalBlueprint first = PersonalBlueprint.builder().productKey("a").build();
    first.setSourceClientId("versekit");
    PersonalBlueprint second = PersonalBlueprint.builder().productKey("b").build();
    second.setSourceClientId("versekit");
    PersonalBlueprint gone = PersonalBlueprint.builder().productKey("c").build();
    gone.setSourceClientId("retired-tool");
    PersonalBlueprint none = PersonalBlueprint.builder().productKey("d").build();
    when(repository.findAllByOwnerUserId(eq(SUB), any()))
        .thenReturn(new PageImpl<>(List.of(first, second, gone, none)));
    when(exchangeClientRepository.findDisplayNamesByClientIdIn(Set.of("versekit", "retired-tool")))
        .thenReturn(List.of(new ExchangeClientDisplayName("versekit", "VerseKit")));
    when(mapper.toResponse(any(), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.listOwn(SUB, null, PageRequest.of(0, 10));

    verify(exchangeClientRepository, times(1)).findDisplayNamesByClientIdIn(any());
    verify(mapper).toResponse(first, true, "VerseKit", BlueprintOutputCategory.OTHER);
    verify(mapper).toResponse(second, true, "VerseKit", BlueprintOutputCategory.OTHER);
    verify(mapper).toResponse(gone, true, null, BlueprintOutputCategory.OTHER);
    verify(mapper).toResponse(none, true, null, BlueprintOutputCategory.OTHER);
  }

  @Test
  void listOwn_withoutAnySourceClient_skipsTheRegistry() {
    PersonalBlueprint entity = PersonalBlueprint.builder().productKey("k").build();
    when(repository.findAllByOwnerUserId(eq(SUB), any()))
        .thenReturn(new PageImpl<>(List.of(entity)));
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.listOwn(SUB, null, PageRequest.of(0, 10));

    verifyNoInteractions(exchangeClientRepository);
    verify(mapper).toResponse(entity, true, null, BlueprintOutputCategory.OTHER);
  }

  @Test
  void update_namesTheSourceClientInItsResponse() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(SUB)
            .productKey("k")
            .productName("N")
            .build();
    entity.setSourceClientId("versekit");
    entity.setVersion(1L);
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));
    when(repository.save(entity)).thenReturn(entity);
    when(exchangeClientRepository.findDisplayNamesByClientIdIn(Set.of("versekit")))
        .thenReturn(List.of(new ExchangeClientDisplayName("versekit", "VerseKit")));
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.update(SUB, id, new PersonalBlueprintUpdateRequest(null, "n", 1L));

    verify(mapper).toResponse(entity, true, "VerseKit", BlueprintOutputCategory.OTHER);
  }

  @Test
  void add_stampsResolvedProductAndSaves_whenNotOwned() {
    when(blueprintProductService.resolveByProductKey("k"))
        .thenReturn(Optional.of(new ResolvedProduct("k", "Arclight Pistol", null)));
    when(repository.existsByOwnerUserIdAndProductKey(SUB, "k")).thenReturn(false);
    when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(mapper.toResponse(any(), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    Instant acquired = Instant.parse("2026-02-03T00:00:00Z");
    service.add(SUB, new PersonalBlueprintCreateRequest("k", acquired, "note"));

    ArgumentCaptor<PersonalBlueprint> captor = ArgumentCaptor.forClass(PersonalBlueprint.class);
    verify(repository).save(captor.capture());
    PersonalBlueprint saved = captor.getValue();
    assertEquals(SUB, saved.getOwnerUserId());
    assertEquals("k", saved.getProductKey());
    assertEquals("Arclight Pistol", saved.getProductName());
    assertEquals(acquired, saved.getAcquiredAt());
    assertEquals("note", saved.getNote());
    verify(auditService)
        .record(
            eq(BlueprintAuditEventType.BLUEPRINT_ADDED),
            any(),
            eq("Arclight Pistol"),
            eq(SUB),
            any());
  }

  @Test
  void add_attachesOutputItemReference_whenProductResolvesOne() {
    UUID itemId = UUID.randomUUID();
    GameItem ref = new GameItem();
    when(blueprintProductService.resolveByProductKey("k"))
        .thenReturn(Optional.of(new ResolvedProduct("k", "Name", itemId)));
    when(repository.existsByOwnerUserIdAndProductKey(SUB, "k")).thenReturn(false);
    when(gameItemRepository.getCanonicalReferenceById(itemId)).thenReturn(ref);
    when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(mapper.toResponse(any(), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.add(SUB, new PersonalBlueprintCreateRequest("k", null, null));

    ArgumentCaptor<PersonalBlueprint> captor = ArgumentCaptor.forClass(PersonalBlueprint.class);
    verify(repository).save(captor.capture());
    assertSame(ref, captor.getValue().getOutputItem());
  }

  /**
   * REQ-OBS-004 / CWE-117: the admin add-on-behalf line echoes the RAW, client-supplied product key
   * (not the resolved product's), so a newline plus a fabricated level prefix would otherwise read
   * as a genuine second log line during triage. The value must go through {@code LogSafe} first.
   */
  @Test
  void addForUser_sanitisesTheClientSuppliedProductKeyBeforeLoggingIt() {
    String forged = "k\nERROR --- forged line";
    when(blueprintProductService.resolveByProductKey(forged))
        .thenReturn(Optional.of(new ResolvedProduct("k", "Arclight Pistol", null)));
    when(repository.existsByOwnerUserIdAndProductKey(SUB, "k")).thenReturn(false);
    when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    when(mapper.toResponse(any(), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    Logger logger = (Logger) LoggerFactory.getLogger(PersonalBlueprintService.class);
    ListAppender<ILoggingEvent> appender = new ListAppender<>();
    appender.start();
    logger.addAppender(appender);
    try {
      service.addForUser(SUB, new PersonalBlueprintCreateRequest(forged, null, null));

      String line =
          appender.list.stream()
              .map(ILoggingEvent::getFormattedMessage)
              .filter(m -> m.contains("Admin added blueprint"))
              .findFirst()
              .orElseThrow(() -> new AssertionError("expected the admin-add log line"));
      assertFalse(line.contains("\n"), "no control character may survive into the log: " + line);
      assertTrue(line.contains("k?ERROR"), "the value is kept, only neutralised: " + line);
    } finally {
      logger.detachAppender(appender);
    }
  }

  @Test
  void add_throwsDuplicate_whenAlreadyOwned() {
    when(blueprintProductService.resolveByProductKey("k"))
        .thenReturn(Optional.of(new ResolvedProduct("k", "Name", null)));
    when(repository.existsByOwnerUserIdAndProductKey(SUB, "k")).thenReturn(true);

    assertThrows(
        DuplicateEntityException.class,
        () -> service.add(SUB, new PersonalBlueprintCreateRequest("k", null, null)));
    verify(repository, never()).save(any());
  }

  @Test
  void add_throwsNotFound_whenProductKeyUnresolved() {
    when(blueprintProductService.resolveByProductKey("ghost")).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () -> service.add(SUB, new PersonalBlueprintCreateRequest("ghost", null, null)));
  }

  @Test
  void addBatch_countsAddedAlreadyOwnedAndUnresolved() {
    when(blueprintProductService.resolveByProductKey("a"))
        .thenReturn(Optional.of(new ResolvedProduct("a", "A", null)));
    when(blueprintProductService.resolveByProductKey("a-dup"))
        .thenReturn(Optional.of(new ResolvedProduct("a", "A", null)));
    when(blueprintProductService.resolveByProductKey("b"))
        .thenReturn(Optional.of(new ResolvedProduct("b", "B", null)));
    when(blueprintProductService.resolveByProductKey("z")).thenReturn(Optional.empty());
    when(repository.existsByOwnerUserIdAndProductKey(SUB, "a")).thenReturn(false);
    when(repository.existsByOwnerUserIdAndProductKey(SUB, "b")).thenReturn(true);
    when(repository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    PersonalBlueprintBatchResult result =
        service.addBatch(SUB, Arrays.asList("a", "b", "a-dup", "z", null));

    assertEquals(1, result.added());
    assertEquals(2, result.skippedAlreadyOwned());
    assertEquals(2, result.skippedUnresolved());
    verify(repository, org.mockito.Mockito.times(1)).save(any());
    verify(auditService)
        .record(
            eq(BlueprintAuditEventType.BLUEPRINT_BATCH_ADDED), isNull(), isNull(), eq(SUB), any());
  }

  @Test
  void update_appliesChanges_whenVersionMatches() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(SUB)
            .productKey("k")
            .productName("N")
            .build();
    entity.setVersion(3L);
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    Instant acquired = Instant.parse("2026-03-04T00:00:00Z");
    service.update(SUB, id, new PersonalBlueprintUpdateRequest(acquired, "edited", 3L));

    assertEquals(acquired, entity.getAcquiredAt());
    assertEquals("edited", entity.getNote());
    verify(repository).save(entity);
    verify(auditService)
        .record(eq(BlueprintAuditEventType.BLUEPRINT_UPDATED), eq(id), eq("N"), eq(SUB), any());
  }

  @Test
  void update_withNothingChanged_recordsNothing() {
    UUID id = UUID.randomUUID();
    Instant acquired = Instant.parse("2026-03-04T00:00:00Z");
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(SUB)
            .productKey("k")
            .productName("N")
            .acquiredAt(acquired)
            .note("same")
            .build();
    entity.setVersion(3L);
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.update(SUB, id, new PersonalBlueprintUpdateRequest(acquired, "same", 3L));

    verifyNoInteractions(auditService);
  }

  @Test
  void update_throwsOptimisticLock_whenVersionStale() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity = PersonalBlueprint.builder().id(id).ownerUserId(SUB).build();
    entity.setVersion(3L);
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));

    assertThrows(
        ObjectOptimisticLockingFailureException.class,
        () -> service.update(SUB, id, new PersonalBlueprintUpdateRequest(null, null, 2L)));
    verify(repository, never()).save(any());
  }

  @Test
  void update_throwsNotFound_whenMissingOrForeign() {
    UUID id = UUID.randomUUID();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () -> service.update(SUB, id, new PersonalBlueprintUpdateRequest(null, null, 1L)));
  }

  @Test
  void delete_removesOwnedEntity() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity = PersonalBlueprint.builder().id(id).ownerUserId(SUB).build();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));

    service.delete(SUB, id);

    verify(repository).delete(entity);
    verify(auditService)
        .record(eq(BlueprintAuditEventType.BLUEPRINT_REMOVED), eq(id), any(), eq(SUB), any());
  }

  @Test
  void delete_throwsNotFound_whenMissingOrForeign() {
    UUID id = UUID.randomUUID();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.empty());

    assertThrows(NotFoundException.class, () -> service.delete(SUB, id));
  }

  @Test
  void delete_throwsConflict_andDoesNotDelete_whenEntryIsDefault() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder().id(id).ownerUserId(SUB).productKey("s-38 pistol").build();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));
    when(defaultBlueprintKeyService.isDefault("s-38 pistol")).thenReturn(true);

    assertThrows(BusinessConflictException.class, () -> service.delete(SUB, id));
    verify(repository, never()).delete(any());
    verifyNoInteractions(auditService);
  }

  @Test
  void deleteAllOwn_delegatesToOwnerScopedBulkDeleteAndReturnsCount() {
    when(repository.deleteRemovableByOwnerUserId(SUB)).thenReturn(4);

    int removed = service.deleteAllOwn(SUB);

    assertEquals(4, removed);
    verify(repository).deleteRemovableByOwnerUserId(SUB);
    verify(auditService)
        .record(
            eq(BlueprintAuditEventType.BLUEPRINT_ALL_REMOVED), isNull(), isNull(), eq(SUB), any());
  }

  @Test
  void deleteAllOwn_thatRemovedNothing_recordsNothing() {
    when(repository.deleteRemovableByOwnerUserId(SUB)).thenReturn(0);

    service.deleteAllOwn(SUB);

    verifyNoInteractions(auditService);
  }

  @Test
  void aProductKeyUpgradeKeepsCorrectionsOnTheSameOwnedRow() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint owned = PersonalBlueprint.builder().id(id).productKey("pistol").build();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(owned));
    when(productCorrections.markers(List.of("pistol")))
        .thenReturn(new CatalogueCorrectionMarkersDto(Map.of()));
    assertTrue(service.correctionsForOwn(SUB, id).byRecord().isEmpty());

    String guid = UUID.randomUUID().toString();
    owned.setProductKey(guid);
    var markers =
        List.of(
            new CatalogueCorrectionMarkerDto(
                "craftTimeSeconds",
                null,
                "75",
                null,
                "Assembly time",
                CatalogueCorrection.Source.SCMDB,
                UUID.randomUUID()));
    when(productCorrections.markers(List.of(guid)))
        .thenReturn(new CatalogueCorrectionMarkersDto(Map.of(guid, markers)));

    assertEquals(Map.of(id.toString(), markers), service.correctionsForOwn(SUB, id).byRecord());
  }

  @Test
  void recipeForOwn_loadsOwnedThenDelegatesToProductService() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(SUB)
            .productKey("k")
            .productName("Name")
            .build();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));
    PersonalBlueprintRecipeResponse recipe =
        new PersonalBlueprintRecipeResponse(
            "Name", 2, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), null, null,
            null);
    when(blueprintProductService.resolveRecipe("k")).thenReturn(Optional.of(recipe));

    assertSame(recipe, service.recipeForOwn(SUB, id));
  }

  @Test
  void recipeForOwn_fallsBackToEmptyGraphWithOwnedName_whenProductUnresolved() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(SUB)
            .productKey("k")
            .productName("Name")
            .build();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.of(entity));
    when(blueprintProductService.resolveRecipe("k")).thenReturn(Optional.empty());

    PersonalBlueprintRecipeResponse result = service.recipeForOwn(SUB, id);

    assertEquals("Name", result.productName());
    assertEquals(0, result.variantCount());
    assertTrue(result.requirementGroups().isEmpty());
    assertTrue(result.ingredients().isEmpty());
  }

  @Test
  void recipeForOwn_throwsNotFound_whenMissingOrForeign() {
    UUID id = UUID.randomUUID();
    when(repository.findByIdAndOwnerUserId(id, SUB)).thenReturn(Optional.empty());

    assertThrows(NotFoundException.class, () -> service.recipeForOwn(SUB, id));
  }

  @Test
  void listForUser_delegatesToOwnerLookupWithTargetSub() {
    when(repository.findAllByOwnerUserId(eq(TARGET), any())).thenReturn(new PageImpl<>(List.of()));

    service.listForUser(TARGET, null, PageRequest.of(0, 10));

    verify(repository).findAllByOwnerUserId(eq(TARGET), any());
  }

  @Test
  void updateForUser_appliesByIdAlone_whenVersionMatches() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder().id(id).ownerUserId(OTHER_USER).productKey("k").build();
    entity.setVersion(5L);
    when(repository.findById(id)).thenReturn(Optional.of(entity));
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());

    service.updateForUser(id, new PersonalBlueprintUpdateRequest(null, "edited", 5L));

    assertEquals("edited", entity.getNote());
    verify(repository).save(entity);
  }

  private static final ActorRef ADMIN_ACTOR = new ActorRef(UUID.randomUUID(), "Ada");

  private List<NoticeEvent> published(int expected) {
    ArgumentCaptor<Object> captured = ArgumentCaptor.forClass(Object.class);
    verify(eventPublisher, times(expected)).publishEvent(captured.capture());
    return captured.getAllValues().stream().map(NoticeEvent.class::cast).toList();
  }

  @Test
  void anAdminsUpdateTellsTheOwnerWithTheBlueprintsName() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder().id(id).ownerUserId(OTHER_USER).productKey("k").build();
    entity.setVersion(5L);
    when(repository.findById(id)).thenReturn(Optional.of(entity));
    when(repository.save(entity)).thenReturn(entity);
    when(mapper.toResponse(eq(entity), anyBoolean(), any(), any())).thenReturn(sampleResponse());
    when(userService.currentActor()).thenReturn(ADMIN_ACTOR);

    service.updateForUser(id, new PersonalBlueprintUpdateRequest(null, "edited", 5L));

    NoticeEvent notice = published(1).getFirst();
    assertEquals(NotificationEventType.BLUEPRINT_CHANGED_BY_ADMIN, notice.eventType());
    assertEquals(OTHER_USER, notice.contextRecipientUserId());
    assertEquals("UPDATED", notice.renderParams().get("changeCode"));
    assertEquals("Ada", notice.renderParams().get("actor"));
  }

  @Test
  void anAdminsDeleteTellsTheOwnerUnlessTheAdminIsTheOwner() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(OTHER_USER)
            .productName("Arden-SL Core")
            .build();
    when(repository.findById(id)).thenReturn(Optional.of(entity));
    when(userService.currentActor()).thenReturn(ADMIN_ACTOR);

    service.deleteForUser(id);

    NoticeEvent notice = published(1).getFirst();
    assertEquals("DELETED", notice.renderParams().get("changeCode"));
    assertEquals("Arden-SL Core", notice.renderParams().get("subject"));
  }

  @Test
  void anAdminDeletingTheirOwnBlueprintTellsNobody() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder().id(id).ownerUserId(ADMIN_ACTOR.id()).build();
    when(repository.findById(id)).thenReturn(Optional.of(entity));
    when(userService.currentActor()).thenReturn(ADMIN_ACTOR);

    service.deleteForUser(id);

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }

  @Test
  void anAdminsImportTellsTheMemberHowManyBlueprintsCame() {
    when(userService.currentActor()).thenReturn(ADMIN_ACTOR);

    service.announceImportByAdmin(TARGET, new BlueprintImportResultDto(5, 1, 0, 2, 0));

    NoticeEvent notice = published(1).getFirst();
    assertEquals("IMPORTED", notice.renderParams().get("changeCode"));
    assertEquals("5×", notice.renderParams().get("subject"));
  }

  @Test
  void anImportThatChangedNothingAnnouncesNothing() {
    service.announceImportByAdmin(TARGET, new BlueprintImportResultDto(0, 1, 3, 2, 0));

    verify(eventPublisher, never()).publishEvent(any(Object.class));
  }

  @Test
  void thePurgeTellsEachMemberWhoLostBlueprintsExceptTheAdmin() {
    PersonalBlueprintRepository.OwnerBlueprintCount mine =
        org.mockito.Mockito.mock(PersonalBlueprintRepository.OwnerBlueprintCount.class);
    PersonalBlueprintRepository.OwnerBlueprintCount theirs =
        org.mockito.Mockito.mock(PersonalBlueprintRepository.OwnerBlueprintCount.class);
    when(mine.getOwnerId()).thenReturn(ADMIN_ACTOR.id());
    when(theirs.getOwnerId()).thenReturn(OTHER_USER);
    when(theirs.getBlueprintCount()).thenReturn(12L);
    when(repository.countRemovableByOwner()).thenReturn(List.of(mine, theirs));
    when(repository.deleteAllRemovable()).thenReturn(15);
    when(userService.currentActor()).thenReturn(ADMIN_ACTOR);

    service.deleteAllForAllUsers();

    NoticeEvent notice = published(1).getFirst();
    assertEquals(NotificationEventType.BLUEPRINT_PURGED_BY_ADMIN, notice.eventType());
    assertEquals(OTHER_USER, notice.contextRecipientUserId());
    assertEquals("12", notice.renderParams().get("count"));
  }

  @Test
  void updateForUser_throwsNotFound_whenIdUnknown() {
    UUID id = UUID.randomUUID();
    when(repository.findById(id)).thenReturn(Optional.empty());

    assertThrows(
        NotFoundException.class,
        () -> service.updateForUser(id, new PersonalBlueprintUpdateRequest(null, null, 1L)));
  }

  @Test
  void deleteForUser_removesById() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity = PersonalBlueprint.builder().id(id).ownerUserId(OTHER_USER).build();
    when(repository.findById(id)).thenReturn(Optional.of(entity));

    service.deleteForUser(id);

    verify(repository).delete(entity);
  }

  @Test
  void deleteForUser_throwsNotFound_whenIdUnknown() {
    UUID id = UUID.randomUUID();
    when(repository.findById(id)).thenReturn(Optional.empty());

    assertThrows(NotFoundException.class, () -> service.deleteForUser(id));
  }

  @Test
  void deleteForUser_throwsConflict_andDoesNotDelete_whenEntryIsDefault() {
    UUID id = UUID.randomUUID();
    PersonalBlueprint entity =
        PersonalBlueprint.builder()
            .id(id)
            .ownerUserId(OTHER_USER)
            .productKey("p4-ar rifle")
            .build();
    when(repository.findById(id)).thenReturn(Optional.of(entity));
    when(defaultBlueprintKeyService.isDefault("p4-ar rifle")).thenReturn(true);

    assertThrows(BusinessConflictException.class, () -> service.deleteForUser(id));
    verify(repository, never()).delete(any());
  }

  @Test
  void deleteAllForAllUsers_delegatesToGlobalBulkDeleteAndReturnsCount() {
    when(repository.deleteAllRemovable()).thenReturn(7);
    org.mockito.Mockito.lenient().when(userService.currentActor()).thenReturn(ADMIN_ACTOR);

    int removed = service.deleteAllForAllUsers();

    assertEquals(7, removed);
    verify(repository).deleteAllRemovable();
    verify(auditService)
        .record(
            eq(BlueprintAuditEventType.BLUEPRINT_PURGED_ALL_USERS),
            isNull(),
            isNull(),
            isNull(),
            any());
  }
}
