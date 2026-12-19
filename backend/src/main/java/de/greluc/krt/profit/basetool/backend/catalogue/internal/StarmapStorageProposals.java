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

package de.greluc.krt.profit.basetool.backend.catalogue.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.kernel.BusinessConflictException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The storage places the game's player storage proposes (REQ-P4K-086): a visible starmap object, or
 * one the game hides in the starmap but places in a live star system, with a registration of its
 * own, shown to players and holding no impounded goods, that uses no other object's storage, lies
 * inside no object with a registration of its own, carries no storage place, is linked by no city
 * or space station and was not dismissed. An admin confirms a proposal by creating the storage
 * place (REQ-P4K-036) or dismisses it for good; the import never creates one.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StarmapStorageProposals {

  /** The order of the list: by star system, then by English name, else class name. */
  private static final Comparator<StarmapObject> ORDER =
      Comparator.comparing(
              StarmapObject::getStarSystem, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
          .thenComparing(
              StarmapStorageProposals::displayName,
              Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER));

  private final StarmapObjectRepository objectRepository;
  private final StarmapVisibility visibility;
  private final AuditRecorder auditRecorder;
  private final CatalogueAdminLiveSync adminLiveSync;

  /**
   * Pages the open proposals, each with the objects whose storage it holds.
   *
   * @param pageable the page
   * @return the page of proposals, ordered by star system and name
   */
  @NotNull
  public Page<StarmapStorageProposalDto> proposals(@NotNull Pageable pageable) {
    Set<String> liveSystems = visibility.liveSystems();
    List<StarmapObject> open = open(liveSystems).stream().sorted(ORDER).toList();
    int from = (int) Math.min(pageable.getOffset(), open.size());
    int to = Math.min(from + pageable.getPageSize(), open.size());
    List<StarmapObject> slice = open.subList(from, to);
    Map<UUID, List<StarmapObjectRefDto>> sharers = sharers(slice);
    return new PageImpl<>(
        slice.stream()
            .map(o ->
                toDto(
                    o,
                    !StarmapVisibility.isVisible(o, liveSystems),
                    sharers.getOrDefault(o.getId(), List.of())))
            .toList(),
        pageable,
        open.size());
  }

  /**
   * Counts the open proposals.
   *
   * @return how many proposals are open
   */
  public long openCount() {
    return open(visibility.liveSystems()).size();
  }

  /**
   * Whether an object carries an open proposal, so that a storage place may sit on it even though
   * the game hides it in the starmap (REQ-P4K-036).
   *
   * @param object the object
   * @return {@code true} when the object is proposed now
   */
  public boolean isOpen(@NotNull StarmapObject object) {
    return objectRepository.isStorageProposalCandidate(object.getId())
        && qualifies(object, visibility.liveSystems());
  }

  /**
   * Dismisses an open proposal for good, audited; the object is never proposed again.
   *
   * @param objectId the object the proposal is on
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no object has the
   *     id
   * @throws BusinessConflictException when the object carries no open proposal, because it was
   *     dismissed, confirmed or no longer qualifies since the admin read the list
   */
  @Transactional
  public void dismiss(@NotNull UUID objectId) {
    StarmapObject object =
        Entities.require(objectRepository.findById(objectId), "Starmap object not found");
    if (!isOpen(object) || objectRepository.dismissStorageProposal(objectId) == 0) {
      throw new BusinessConflictException("The storage-place proposal is no longer open.");
    }
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED,
        object.getId(),
        object.getClassName(),
        null,
        AuditDetails.of("guid", object.getP4kUuid()));
    adminLiveSync.starmapChanged();
  }

  /**
   * Reads the open proposals' objects.
   *
   * @param liveSystems the normalised names of the live-available UEX star systems
   * @return the candidates the placement rule of a proposal admits
   */
  @NotNull
  private List<StarmapObject> open(@NotNull Set<String> liveSystems) {
    return objectRepository.findStorageProposalCandidates().stream()
        .filter(o -> qualifies(o, liveSystems))
        .toList();
  }

  /**
   * The placement rule of a proposal: the object is visible (REQ-P4K-038), or the game hides it in
   * the starmap while it is placed in a live star system, unretired and without an admin override.
   *
   * @param object the candidate
   * @param liveSystems the normalised names of the live-available UEX star systems
   * @return {@code true} when the candidate is proposed
   */
  private static boolean qualifies(
      @NotNull StarmapObject object, @NotNull Set<String> liveSystems) {
    return StarmapVisibility.isVisible(object, liveSystems)
        || (!object.isP4kRetired()
            && object.getVisibilityOverride() == null
            && StarmapVisibility.isPlaced(object, liveSystems));
  }

  /**
   * Reads the objects that use the storage of a set of objects, without the retired ones.
   *
   * @param inventories the objects holding the storage
   * @return the references by the id of the object whose storage they use, ordered by name
   */
  @NotNull
  private Map<UUID, List<StarmapObjectRefDto>> sharers(@NotNull List<StarmapObject> inventories) {
    if (inventories.isEmpty()) {
      return Map.of();
    }
    return objectRepository
        .findByStorageInventoryIdIn(inventories.stream().map(StarmapObject::getId).toList())
        .stream()
        .filter(o -> !o.isP4kRetired())
        .sorted(
            Comparator.comparing(
                StarmapStorageProposals::displayName,
                Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
        .collect(
            Collectors.groupingBy(
                StarmapObject::getStorageInventoryId,
                Collectors.mapping(
                    o ->
                        new StarmapObjectRefDto(
                            o.getId(), o.getClassName(), o.getName(), o.getNameDe()),
                    Collectors.toUnmodifiableList())));
  }

  /**
   * Maps a proposal.
   *
   * @param o the object
   * @param hiddenInStarmap whether the object is not visible (REQ-P4K-038)
   * @param sharedBy the objects whose storage it holds
   * @return its DTO
   */
  @NotNull
  private static StarmapStorageProposalDto toDto(
      @NotNull StarmapObject o,
      boolean hiddenInStarmap,
      @NotNull List<StarmapObjectRefDto> sharedBy) {
    return new StarmapStorageProposalDto(
        o.getId(),
        o.getP4kUuid(),
        o.getClassName(),
        o.getType(),
        o.getStarSystem(),
        o.getName(),
        o.getNameDe(),
        hiddenInStarmap,
        new StarmapStorageDto(
            Objects.requireNonNull(o.getStorageSlots(), "A proposal has a registration."),
            o.getStorageVisibleToPlayer(),
            o.getStorageLawful(),
            o.getStorageImpoundLocation()),
        sharedBy);
  }

  /**
   * The name an object is listed by.
   *
   * @param o the object
   * @return its English P4K name, else its class name, else {@code null}
   */
  @Nullable
  private static String displayName(@NotNull StarmapObject o) {
    return o.getName() != null ? o.getName() : o.getClassName();
  }
}
