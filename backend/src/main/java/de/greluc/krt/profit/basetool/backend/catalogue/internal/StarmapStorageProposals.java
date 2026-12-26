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
import de.greluc.krt.profit.basetool.backend.kernel.ListPages;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The open storage-place proposals (REQ-P4K-086). The game's player storage proposes a visible
 * starmap object, or one the game hides in the starmap but places in a live star system, with a
 * registration of its own, shown to players and holding no impounded goods, that uses no other
 * object's storage, lies inside no object with a registration of its own and is linked by no city
 * or space station. UEX proposes every object a live city or space station links to, unless it is
 * retired or an admin hid it. An object with a storage place or a dismissed proposal is never
 * proposed. An admin confirms a proposal by creating the storage place (REQ-P4K-036) or dismisses
 * it for good; no import creates one.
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
  private final StarmapObjectLocks objectLocks;
  private final StarmapVisibility visibility;
  private final UexStoragePlaceRows uexPlaceRows;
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
    Map<UUID, List<StarmapPlaceRow>> uexPlaces = uexPlaceRows.liveByObject();
    List<StarmapObject> open =
        open(liveSystems, uexPlaces.keySet()).stream().sorted(ORDER).toList();
    Page<StarmapObject> page = ListPages.page(open, pageable);
    Map<UUID, List<StarmapObjectRefDto>> sharers = sharers(page.getContent());
    return page.map(o ->
        toDto(
            o,
            !StarmapVisibility.isVisible(o, liveSystems),
            uexPlaces.getOrDefault(o.getId(), List.of()),
            sharers.getOrDefault(o.getId(), List.of())));
  }

  /**
   * Counts the open proposals.
   *
   * @return how many proposals are open
   */
  public long openCount() {
    return open(visibility.liveSystems(), uexPlaceRows.liveByObject().keySet()).size();
  }

  /**
   * Lists the live cities and space stations that open proposals stand for.
   *
   * @return the UEX rows
   */
  @NotNull
  public List<StarmapPlaceRow> proposedUexPlaces() {
    Map<UUID, List<StarmapPlaceRow>> uexPlaces = uexPlaceRows.liveByObject();
    return open(visibility.liveSystems(), uexPlaces.keySet()).stream()
        .flatMap(object -> uexPlaces.getOrDefault(object.getId(), List.of()).stream())
        .toList();
  }

  /**
   * Lists the live cities and space stations whose object carries neither a storage place nor a
   * dismissed proposal and can get no proposal, as it is retired or an admin hid it.
   *
   * @return the UEX rows
   */
  @NotNull
  public List<StarmapPlaceRow> unproposableUexPlaces() {
    Set<String> liveSystems = visibility.liveSystems();
    Map<UUID, List<StarmapPlaceRow>> uexPlaces = uexPlaceRows.liveByObject();
    return objectRepository.findStorageProposalCandidates().stream()
        .filter(object -> !qualifies(object, liveSystems, uexPlaces.keySet()))
        .flatMap(object -> uexPlaces.getOrDefault(object.getId(), List.of()).stream())
        .toList();
  }

  /**
   * Whether an object carries an open proposal, so that a storage place may sit on it even though
   * it is not visible (REQ-P4K-036).
   *
   * @param object the object
   * @return {@code true} when the object is proposed now
   */
  public boolean isOpen(@NotNull StarmapObject object) {
    return objectRepository.isStorageProposalCandidate(object.getId())
        && qualifies(object, visibility.liveSystems(), uexPlaceRows.liveByObject().keySet());
  }

  /**
   * Dismisses an open proposal for good, audited; the object is never proposed again.
   *
   * @param seen the object the proposal is on, as the admin saw it
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when no object has the
   *     id
   * @throws BusinessConflictException when the id stands for another object of the game, or the
   *     object carries no open proposal, because it was dismissed, confirmed or no longer qualifies
   *     since the admin read the list
   */
  @Transactional
  public void dismiss(@NotNull SeenStarmapObject seen) {
    StarmapObject object = objectLocks.lock(seen);
    if (!isOpen(object) || objectRepository.dismissStorageProposal(seen.id()) == 0) {
      throw new BusinessConflictException("The storage-place proposal is no longer open.");
    }
    auditRecorder.record(
        CatalogueAuditEventType.CATALOGUE_STORAGE_PLACE_PROPOSAL_DISMISSED,
        object.getId(),
        object.getClassName(),
        null,
        AuditDetails.of("guid", object.getP4kUuid()));
    adminLiveSync.storageProposalsChanged();
  }

  /**
   * Reads the open proposals' objects.
   *
   * @param liveSystems the normalised names of the live-available UEX star systems
   * @param uexLinked the objects a live city or space station links to
   * @return the candidates the placement rule of a proposal admits
   */
  @NotNull
  private List<StarmapObject> open(@NotNull Set<String> liveSystems, @NotNull Set<UUID> uexLinked) {
    return objectRepository.findStorageProposalCandidates().stream()
        .filter(o -> qualifies(o, liveSystems, uexLinked))
        .toList();
  }

  /**
   * The placement rule of a proposal: a retired object and one an admin hid never qualify; any
   * other does when a live city or space station links to it, when it is visible (REQ-P4K-038), or
   * when the game hides it in the starmap while it is placed in a live star system.
   *
   * @param object the candidate
   * @param liveSystems the normalised names of the live-available UEX star systems
   * @param uexLinked the objects a live city or space station links to
   * @return {@code true} when the candidate is proposed
   */
  private static boolean qualifies(
      @NotNull StarmapObject object,
      @NotNull Set<String> liveSystems,
      @NotNull Set<UUID> uexLinked) {
    if (object.isP4kRetired()
        || object.getVisibilityOverride() == StarmapVisibilityOverride.HIDDEN) {
      return false;
    }
    return uexLinked.contains(object.getId())
        || StarmapVisibility.isVisible(object, liveSystems)
        || StarmapVisibility.isPlaced(object, liveSystems);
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
                Collectors.mapping(StarmapObjectRefDto::of, Collectors.toUnmodifiableList())));
  }

  /**
   * Maps a proposal.
   *
   * @param o the object
   * @param hiddenInStarmap whether the object is not visible (REQ-P4K-038)
   * @param uexPlaces the live cities and space stations linked to the object
   * @param sharedBy the objects whose storage it holds
   * @return its DTO
   */
  @NotNull
  private static StarmapStorageProposalDto toDto(
      @NotNull StarmapObject o,
      boolean hiddenInStarmap,
      @NotNull List<StarmapPlaceRow> uexPlaces,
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
        StarmapStorageDto.of(o),
        uexPlaces.stream().map(StarmapUexPlaceDto::of).toList(),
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
