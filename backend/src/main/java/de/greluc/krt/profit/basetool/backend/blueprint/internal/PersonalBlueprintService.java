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

import de.greluc.krt.profit.basetool.backend.admin.api.events.HangarNotices;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.BlueprintAuditEventType;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintOutput;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintOutputCategory;
import de.greluc.krt.profit.basetool.backend.blueprint.api.BlueprintSource;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprint;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintCreateRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintRepository;
import de.greluc.krt.profit.basetool.backend.blueprint.api.PersonalBlueprintResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityRequest;
import de.greluc.krt.profit.basetool.backend.blueprint.api.RecipeQualityResponse;
import de.greluc.krt.profit.basetool.backend.blueprint.api.ResolvedProduct;
import de.greluc.krt.profit.basetool.backend.blueprint.internal.quality.QualityFormula;
import de.greluc.krt.profit.basetool.backend.catalogue.api.CatalogueCorrectionMarkersDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.UserService;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.notification.api.events.ActorRef;
import de.greluc.krt.profit.basetool.backend.platform.api.ClientDirectory;
import de.greluc.krt.profit.basetool.logging.LogSafe;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owner-scoped domain service for personal blueprints. Every method takes the owner id explicitly
 * and never reads the security context.
 *
 * <p>A stale {@code version} raises {@link ObjectOptimisticLockingFailureException} and a duplicate
 * add {@link DuplicateEntityException}, both mapped to 409.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PersonalBlueprintService {

  /** Whitelist of sort properties accepted on the owned-list endpoint. */
  public static final Set<String> SORTABLE_FIELDS =
      Set.of("productName", "acquiredAt", "createdAt", "updatedAt");

  /** Default sort property when the caller does not specify one. */
  public static final String DEFAULT_SORT_FIELD = "updatedAt";

  private final PersonalBlueprintRepository repository;
  private final PersonalBlueprintMapper mapper;
  private final BlueprintProductService blueprintProductService;
  private final BlueprintProductCorrections productCorrections;
  private final GameItemRepository gameItemRepository;
  private final DefaultBlueprintKeyService defaultBlueprintKeyService;
  private final AuditRecorder auditRecorder;
  private final ClientDirectory clientDirectory;
  private final ApplicationEventPublisher eventPublisher;
  private final UserService userService;

  /**
   * Owner-scoped paged list of owned blueprints, optionally filtered by a case-insensitive product
   * name substring.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param query optional case-insensitive product-name filter
   * @param pageable page request (sort fields whitelisted by {@link #SORTABLE_FIELDS})
   * @return paged response DTOs
   */
  public Page<PersonalBlueprintResponse> listOwn(
      @NotNull UUID ownerUserId, @Nullable String query, @NotNull Pageable pageable) {
    Page<PersonalBlueprint> page =
        (query == null || query.isBlank())
            ? repository.findAllByOwnerUserId(ownerUserId, pageable)
            : repository.findAllByOwnerUserIdAndProductNameContainingIgnoreCase(
                ownerUserId, query.trim(), pageable);
    Map<String, String> clientNames = clientNames(page.getContent());
    List<String> keys =
        page.stream()
            .filter(entity -> entity.getOutputItem() != null)
            .map(PersonalBlueprint::getProductKey)
            .toList();
    Map<String, BlueprintOutputCategory> categories =
        keys.isEmpty()
            ? Map.of()
            : repository.findOutputsByOwnerUserIdAndProductKeyIn(ownerUserId, keys).stream()
                .collect(Collectors.toMap(BlueprintOutput::productKey, BlueprintOutput::category));
    return page.map(entity ->
        toResponse(
            entity,
            clientNames,
            categories.getOrDefault(entity.getProductKey(), BlueprintOutputCategory.OTHER)));
  }

  /**
   * Adds a single blueprint to the caller's owned set. The product key is resolved against the
   * active master list and the canonical name + output item are stamped onto the new row.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param request the add payload (product key + optional acquisition date / note)
   * @return the persisted DTO
   * @throws NotFoundException if the product key matches no active product
   * @throws DuplicateEntityException if the caller already owns the product
   */
  @Transactional
  public PersonalBlueprintResponse add(
      @NotNull UUID ownerUserId, @NotNull PersonalBlueprintCreateRequest request) {
    return add(ownerUserId, request, BlueprintSource.MANUAL, null);
  }

  /**
   * Adds a single blueprint as {@link #add(UUID, PersonalBlueprintCreateRequest)} does, recording
   * where it came from (REQ-INV-054).
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param request the add payload (product key + optional acquisition date / note)
   * @param source where the blueprint came from
   * @param sourceClientId the exchange client that adds it, or {@code null}
   * @return the persisted DTO
   * @throws NotFoundException if the product key matches no active product
   * @throws DuplicateEntityException if the caller already owns the product
   */
  @Transactional
  public PersonalBlueprintResponse add(
      @NotNull UUID ownerUserId,
      @NotNull PersonalBlueprintCreateRequest request,
      @NotNull BlueprintSource source,
      @Nullable String sourceClientId) {
    ResolvedProduct product =
        Entities.require(
            blueprintProductService.resolveByProductKey(request.productKey()),
            () -> "Blueprint product not found: " + request.productKey());
    if (repository.existsByOwnerUserIdAndProductKey(ownerUserId, product.productKey())) {
      throw new DuplicateEntityException(
          "Blueprint '" + product.productName() + "' is already owned.");
    }
    PersonalBlueprint entity =
        PersonalBlueprintFactory.create(
            gameItemRepository, ownerUserId, product, request.acquiredAt(), request.note(), source);
    entity.setSourceClientId(sourceClientId);
    PersonalBlueprint saved = repository.save(entity);
    auditRecorder.record(
        BlueprintAuditEventType.BLUEPRINT_ADDED,
        saved.getId(),
        product.productName(),
        ownerUserId,
        AuditDetails.of("product", product.productKey()));
    log.info(
        "Added personal blueprint id={} productKey='{}' ownerUserId={}",
        saved.getId(),
        product.productKey(),
        ownerUserId);
    return toResponse(saved);
  }

  /**
   * Adds several blueprints, skipping keys already owned, repeated in the request, or not resolving
   * to an active product.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param productKeys the product keys to add
   * @return a summary of how many keys were added vs. skipped and why
   */
  @NotNull
  @Transactional
  public PersonalBlueprintBatchResult addBatch(
      @NotNull UUID ownerUserId, @NotNull List<String> productKeys) {
    int added = 0;
    int alreadyOwned = 0;
    int unresolved = 0;
    Set<String> seenInRequest = new HashSet<>();
    for (String rawKey : productKeys) {
      Optional<ResolvedProduct> resolved =
          rawKey == null ? Optional.empty() : blueprintProductService.resolveByProductKey(rawKey);
      if (resolved.isEmpty()) {
        unresolved++;
        continue;
      }
      ResolvedProduct product = resolved.get();
      if (!seenInRequest.add(product.productKey())
          || repository.existsByOwnerUserIdAndProductKey(ownerUserId, product.productKey())) {
        alreadyOwned++;
        continue;
      }
      PersonalBlueprint entity =
          PersonalBlueprintFactory.create(
              gameItemRepository, ownerUserId, product, null, null, BlueprintSource.MANUAL);
      repository.save(entity);
      added++;
    }
    if (added > 0) {
      auditRecorder.record(
          BlueprintAuditEventType.BLUEPRINT_BATCH_ADDED,
          null,
          null,
          ownerUserId,
          AuditDetails.of("added", added)
              .with("alreadyOwned", alreadyOwned)
              .with("unresolved", unresolved));
    }
    log.info(
        "Batch add for ownerUserId={}: added={} alreadyOwned={} unresolved={}",
        ownerUserId,
        added,
        alreadyOwned,
        unresolved);
    return new PersonalBlueprintBatchResult(added, alreadyOwned, unresolved);
  }

  /**
   * Updates the mutable fields ({@code acquiredAt}, {@code note}) of an owned blueprint with an
   * explicit optimistic-lock check.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param id entry primary key
   * @param request the update payload (carries the expected version)
   * @return the persisted DTO
   * @throws NotFoundException when the entry is missing or owned by someone else
   * @throws ObjectOptimisticLockingFailureException when the supplied version is stale
   */
  @Transactional
  public PersonalBlueprintResponse update(
      @NotNull UUID ownerUserId,
      @NotNull UUID id,
      @NotNull PersonalBlueprintUpdateRequest request) {
    PersonalBlueprint entity = loadOwn(ownerUserId, id);
    PersonalBlueprintResponse response = applyUpdate(entity, request);
    log.info("Updated personal blueprint id={} ownerUserId={}", id, ownerUserId);
    return response;
  }

  /**
   * Deletes an owned blueprint. 404 for an unknown id or a cross-owner attempt.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param id entry primary key
   * @throws NotFoundException when the entry is missing or owned by someone else
   */
  @Transactional
  public void delete(@NotNull UUID ownerUserId, @NotNull UUID id) {
    PersonalBlueprint entity = loadOwn(ownerUserId, id);
    requireRemovable(entity);
    repository.delete(entity);
    recordRemoved(entity);
    log.info("Deleted personal blueprint id={} ownerUserId={}", id, ownerUserId);
  }

  /**
   * Deletes all of the caller's removable blueprints in one bulk statement, keeping the
   * auto-granted defaults (REQ-INV-023, REQ-INV-016). Idempotent.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @return the number of blueprints removed (never counts a preserved default)
   */
  @Transactional
  public int deleteAllOwn(@NotNull UUID ownerUserId) {
    int removed = repository.deleteRemovableByOwnerUserId(ownerUserId);
    if (removed > 0) {
      auditRecorder.record(
          BlueprintAuditEventType.BLUEPRINT_ALL_REMOVED,
          null,
          null,
          ownerUserId,
          AuditDetails.of("removed", removed));
    }
    log.info("Cleared {} personal blueprint(s) for ownerUserId={}", removed, ownerUserId);
    return removed;
  }

  /**
   * Reads the current product's recipe corrections under the stable owned-blueprint id.
   *
   * @param ownerUserId the caller's user id
   * @param id the owned-blueprint entry id
   * @return the markers keyed by entry id, empty for an uncorrected product
   * @throws NotFoundException if the entry is missing or belongs to someone else
   */
  @NotNull
  public CatalogueCorrectionMarkersDto correctionsForOwn(
      @NotNull UUID ownerUserId, @NotNull UUID id) {
    String key = loadOwn(ownerUserId, id).getProductKey();
    var markers = productCorrections.markers(List.of(key)).byRecord().get(key);
    return new CatalogueCorrectionMarkersDto(
        markers == null ? Map.of() : Map.of(id.toString(), markers));
  }

  /**
   * Returns the recipe graph of one of the caller's owned blueprints via {@link
   * BlueprintProductService#resolveRecipe}; an empty graph with the owned name when the product is
   * no longer listed.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param id owned-blueprint entry id
   * @return the recipe view (never {@code null}; empty graph when the product is unresolved)
   * @throws NotFoundException when the entry is missing or owned by someone else
   */
  @NotNull
  public PersonalBlueprintRecipeResponse recipeForOwn(@NotNull UUID ownerUserId, @NotNull UUID id) {
    PersonalBlueprint entity = loadOwn(ownerUserId, id);
    return blueprintProductService
        .resolveRecipe(entity.getProductKey())
        .orElseGet(() ->
            new PersonalBlueprintRecipeResponse(
                entity.getProductName(),
                0,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null));
  }

  /**
   * Computes the values of one of the caller's owned blueprints at a branch and qualities via
   * {@link BlueprintProductService#resolveRecipeQuality} (REQ-INV-074); no values when the product
   * is no longer listed.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param id owned-blueprint entry id
   * @param request the branch and qualities
   * @return the values (never {@code null}; no stats or modes when the product is unresolved)
   * @throws NotFoundException when the entry is missing or owned by someone else
   */
  @NotNull
  public RecipeQualityResponse recipeQualityForOwn(
      @NotNull UUID ownerUserId, @NotNull UUID id, @NotNull RecipeQualityRequest request) {
    PersonalBlueprint entity = loadOwn(ownerUserId, id);
    return blueprintProductService
        .resolveRecipeQuality(entity.getProductKey(), request)
        .orElseGet(() ->
            new RecipeQualityResponse(QualityFormula.FORMULA_VERSION, null, List.of(), List.of()));
  }

  /**
   * Admin-scoped list of a target user's owned blueprints. Delegates to {@link #listOwn}; the ADMIN
   * gate lives on the controller.
   *
   * @param targetSub {@code app_user.id} of the user being inspected
   * @param query optional case-insensitive product-name filter
   * @param pageable page request
   * @return paged response DTOs
   */
  public Page<PersonalBlueprintResponse> listForUser(
      @NotNull UUID targetSub, @Nullable String query, @NotNull Pageable pageable) {
    return listOwn(targetSub, query, pageable);
  }

  /**
   * Admin-scoped single add on behalf of a target user. Delegates to {@link #add}.
   *
   * @param targetSub {@code app_user.id} of the user to add the blueprint for
   * @param request the add payload
   * @return the persisted DTO
   */
  @Transactional
  public PersonalBlueprintResponse addForUser(
      @NotNull UUID targetSub, @NotNull PersonalBlueprintCreateRequest request) {
    PersonalBlueprintResponse response = add(targetSub, request);
    announceByAdmin(targetSub, "ADDED", response.productName());
    log.info(
        "Admin added blueprint productKey='{}' ownerUserId={}",
        LogSafe.text(request.productKey(), 255),
        targetSub);
    return response;
  }

  /**
   * Admin-scoped multi-select add on behalf of a target user. Delegates to {@link #addBatch}.
   *
   * @param targetSub {@code app_user.id} of the user to add the blueprints for
   * @param productKeys the product keys to add
   * @return a summary of added vs. skipped keys
   */
  @NotNull
  @Transactional
  public PersonalBlueprintBatchResult addBatchForUser(
      @NotNull UUID targetSub, @NotNull List<String> productKeys) {
    PersonalBlueprintBatchResult result = addBatch(targetSub, productKeys);
    if (result.added() > 0) {
      announceByAdmin(targetSub, "ADDED", result.added() + "×");
    }
    log.info("Admin batch add for ownerUserId={}: {}", targetSub, result);
    return result;
  }

  /**
   * Admin-scoped update by entry id alone, with the optimistic-lock check.
   *
   * @param id entry primary key
   * @param request the update payload (carries the expected version)
   * @return the persisted DTO
   * @throws NotFoundException when the entry id is unknown
   * @throws ObjectOptimisticLockingFailureException when the supplied version is stale
   */
  @Transactional
  public PersonalBlueprintResponse updateForUser(
      @NotNull UUID id, @NotNull PersonalBlueprintUpdateRequest request) {
    PersonalBlueprint entity =
        Entities.require(repository.findById(id), () -> "PersonalBlueprint not found: " + id);
    PersonalBlueprintResponse response = applyUpdate(entity, request);
    announceByAdmin(entity.getOwnerUserId(), "UPDATED", response.productName());
    log.info("Admin updated blueprint id={} ownerUserId={}", id, entity.getOwnerUserId());
    return response;
  }

  /**
   * Admin-scoped delete by id alone. Logs the owner sub at INFO so the audit trail shows whose data
   * an admin call removed.
   *
   * @param id entry primary key
   * @throws NotFoundException when the entry id is unknown
   */
  @Transactional
  public void deleteForUser(@NotNull UUID id) {
    PersonalBlueprint entity =
        Entities.require(repository.findById(id), () -> "PersonalBlueprint not found: " + id);
    requireRemovable(entity);
    repository.delete(entity);
    recordRemoved(entity);
    announceByAdmin(entity.getOwnerUserId(), "DELETED", entity.getProductName());
    log.info("Admin deleted blueprint id={} ownerUserId={}", id, entity.getOwnerUserId());
  }

  /**
   * Tells a member that an admin applied a blueprint import for them (REQ-HANGAR-008).
   *
   * @param memberId the member
   * @param result the import's counts
   */
  @Transactional
  public void announceImportByAdmin(
      @NotNull UUID memberId, @NotNull BlueprintImportResultDto result) {
    int added = result.added() + result.acquiredAtUpdated();
    if (added > 0) {
      announceByAdmin(memberId, "IMPORTED", added + "×");
    }
  }

  private void announceByAdmin(UUID memberId, String changeCode, String subject) {
    ActorRef actor = userService.currentActor();
    if (memberId.equals(actor.id())) {
      return;
    }
    eventPublisher.publishEvent(
        HangarNotices.blueprintsChanged(memberId, changeCode, subject, actor));
  }

  /**
   * Deletes the removable blueprints of every user in one bulk statement, keeping the auto-granted
   * defaults (REQ-INV-024, REQ-INV-016). Logged at WARN.
   *
   * @return the number of blueprints removed across all users (never counts a preserved default)
   */
  @Transactional
  public int deleteAllForAllUsers() {
    List<PersonalBlueprintRepository.OwnerBlueprintCount> perOwner =
        repository.countRemovableByOwner();
    int removed = repository.deleteAllRemovable();
    if (removed > 0) {
      ActorRef actor = userService.currentActor();
      for (PersonalBlueprintRepository.OwnerBlueprintCount owner : perOwner) {
        if (!owner.getOwnerId().equals(actor.id())) {
          eventPublisher.publishEvent(
              HangarNotices.blueprintsPurged(owner.getOwnerId(), owner.getBlueprintCount(), actor));
        }
      }
      auditRecorder.record(
          BlueprintAuditEventType.BLUEPRINT_PURGED_ALL_USERS,
          null,
          null,
          null,
          AuditDetails.of("removed", removed));
    }
    log.warn("Admin cleared ALL {} removable personal blueprint(s) across every user", removed);
    return removed;
  }

  /**
   * Applies an optimistic-lock-checked update of the mutable fields ({@code acquiredAt}, {@code
   * note}) to an already-loaded managed entity. Shared by the owner-scoped {@link #update} and the
   * admin {@link #updateForUser}.
   *
   * @param entity the managed blueprint entity
   * @param request the update payload (carries the expected version)
   * @return the persisted DTO
   * @throws ObjectOptimisticLockingFailureException when the supplied version is stale
   */
  @NotNull
  private PersonalBlueprintResponse applyUpdate(
      @NotNull PersonalBlueprint entity, @NotNull PersonalBlueprintUpdateRequest request) {
    OptimisticLock.check(
        entity.getVersion(), request.version(), PersonalBlueprint.class, entity.getId());
    List<String> changed = new ArrayList<>();
    if (!Objects.equals(entity.getAcquiredAt(), request.acquiredAt())) {
      changed.add("acquiredAt");
    }
    if (!Objects.equals(entity.getNote(), request.note())) {
      changed.add("note");
    }
    entity.setAcquiredAt(request.acquiredAt());
    entity.setNote(request.note());
    PersonalBlueprint saved = repository.save(entity);
    if (!changed.isEmpty()) {
      auditRecorder.record(
          BlueprintAuditEventType.BLUEPRINT_UPDATED,
          saved.getId(),
          saved.getProductName(),
          saved.getOwnerUserId(),
          AuditDetails.of("changed", String.join(",", changed)));
    }
    return toResponse(saved);
  }

  /**
   * Records the removal of one owned blueprint in the Blueprints audit area.
   *
   * @param entity the blueprint just deleted
   */
  private void recordRemoved(@NotNull PersonalBlueprint entity) {
    auditRecorder.record(
        BlueprintAuditEventType.BLUEPRINT_REMOVED,
        entity.getId(),
        entity.getProductName(),
        entity.getOwnerUserId(),
        AuditDetails.of("product", entity.getProductKey()));
  }

  /**
   * Maps one owned blueprint to its response DTO, looking up its source client's display name.
   *
   * @param entity the owned blueprint
   * @return the response DTO
   */
  @NotNull
  private PersonalBlueprintResponse toResponse(@NotNull PersonalBlueprint entity) {
    var item = entity.getOutputItem();
    BlueprintOutputCategory category =
        item == null
            ? BlueprintOutputCategory.OTHER
            : new BlueprintOutput(
                    entity.getProductKey(),
                    entity.getProductName(),
                    item.getWikiType(),
                    item.getWikiSubType(),
                    item.getClassification(),
                    item.getKind())
                .category();
    return toResponse(entity, clientNames(List.of(entity)), category);
  }

  /**
   * Maps an owned blueprint to its response DTO; {@code removable} is {@code false} for a default
   * blueprint (REQ-INV-016) and {@code sourceClientName} is the registry name of its source client
   * (REQ-INV-054).
   *
   * @param entity the owned blueprint
   * @param category category of the crafted item
   * @param clientNames display names by client id, holding every registered client of the entry
   * @return the response DTO
   */
  @NotNull
  private PersonalBlueprintResponse toResponse(
      @NotNull PersonalBlueprint entity,
      @NotNull Map<String, String> clientNames,
      @NotNull BlueprintOutputCategory category) {
    String clientId = entity.getSourceClientId();
    return mapper.toResponse(
        entity,
        !defaultBlueprintKeyService.isDefault(entity.getProductKey()),
        clientId == null ? null : clientNames.get(clientId),
        DefaultBlueprintCatalog.categoryFor(entity.getProductName(), category));
  }

  /**
   * Resolves the display names of the source clients of the given entries in one registry query,
   * and without any query when none of them came from a client (REQ-INV-054).
   *
   * @param entities the owned blueprints about to be mapped
   * @return display names by client id; an id no longer registered is absent
   */
  @NotNull
  private Map<String, String> clientNames(@NotNull Collection<PersonalBlueprint> entities) {
    Set<String> clientIds = new HashSet<>();
    for (PersonalBlueprint entity : entities) {
      if (entity.getSourceClientId() != null) {
        clientIds.add(entity.getSourceClientId());
      }
    }
    if (clientIds.isEmpty()) {
      return Map.of();
    }
    return clientDirectory.displayNames(clientIds);
  }

  /**
   * Refuses to delete an owned blueprint whose product is in the default set (REQ-INV-016).
   *
   * @param entity the owned blueprint about to be deleted
   * @throws BusinessConflictException when the entry is an auto-granted default
   */
  private void requireRemovable(@NotNull PersonalBlueprint entity) {
    if (defaultBlueprintKeyService.isDefault(entity.getProductKey())) {
      throw new BusinessConflictException("error.personalBlueprint.defaultNotRemovable");
    }
  }

  /**
   * Loads an owned blueprint; an unknown id and another user's row both give 404.
   *
   * @param ownerUserId {@code app_user.id} of the caller
   * @param id entry primary key
   * @return the managed entity
   */
  @NotNull
  private PersonalBlueprint loadOwn(@NotNull UUID ownerUserId, @NotNull UUID id) {
    return repository
        .findByIdAndOwnerUserId(id, ownerUserId)
        .orElseThrow(() -> {
          log.warn("Access denied or not found: ownerUserId={} requested id={}", ownerUserId, id);
          return new NotFoundException("PersonalBlueprint not found: " + id);
        });
  }
}
