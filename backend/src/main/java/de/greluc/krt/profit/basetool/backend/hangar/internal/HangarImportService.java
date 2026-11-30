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

package de.greluc.krt.profit.basetool.backend.hangar.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.HangarAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeMatcher;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipOrigin;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.BadRequestException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.orgunit.api.OrgUnit;
import de.greluc.krt.profit.basetool.backend.scope.api.OrgUnitStampingService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.ObjectMapper;

/**
 * Imports a third-party ship export into a user's hangar.
 *
 * <p>Accepts CCU Game Fleetview, HangarXPLOR Shiplist, Fleetyards, StarJump FleetViewer and the
 * Hangar Extension JSON and CSV exports, auto-detected from the payload. {@link
 * ImportEntryResolver} resolves each entry against the {@code ShipType} rows by progressively
 * looser name matching, the catalogue names with and without their manufacturer word, and, for the
 * slug-carrying formats, a final slug match. A name that may mean several ships takes the member's
 * choice or is reported with its options (REQ-HANGAR-019).
 *
 * <p>Per ship type, each entry is matched to one ship already in the hangar — first by pledge id,
 * then to a ship without a pledge id (preferring the same insurance) — and only the entries left
 * over create ships. A ship bought in-game and a loaner are never matched, and the member's loaners
 * follow the import at its end (REQ-HANGAR-036). A matched ship takes the entry's pledge data;
 * existing ships are never deleted (REQ-HANGAR-015). Every created or matched ship is locked to the
 * origin {@code PLEDGE}, outside its version (REQ-HANGAR-017). Only a ship type a member may hold
 * creates ships, a concept ship that is not hidden included; one the member's hangar already holds
 * is matched but adds none (REQ-P4K-080). Unmatched names and the entries no ship could be created
 * for are reported in {@code skippedShips}.
 *
 * <p>A CCU Game Fleetview upload, which lists loaners as ships, first sets aside at most one entry
 * of each possible loaner type, which creates nothing unless the member chooses to import it as an
 * own ship ({@link ImportLoaners}). The result lists the possible loaners, the member's possible
 * former loaners the upload leaves unexplained and the loaners the import's reconcile added.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class HangarImportService {

  private final ShipRepository shipRepository;
  private final ShipTypeRepository shipTypeRepository;
  private final UserRepository userRepository;
  private final ObjectMapper objectMapper;
  private final OrgUnitStampingService orgUnitStampingService;
  private final AuditRecorder auditRecorder;
  private final HangarUnitLiveSync unitLiveSync;
  private final MemberLoaners memberLoaners;
  private final ImportLoaners importLoaners;

  /**
   * Parses an uploaded ship export, updates the hangar ships it matches and creates the ships it
   * lists beyond them. Unknown names are returned in {@code skippedShips}; names that may mean
   * several ships take the member's choice, else are returned with their options in {@code
   * ambiguousShips} rather than guessed (REQ-HANGAR-019); the possible loaners of a CCU Game
   * Fleetview upload create nothing unless chosen as own ships (REQ-HANGAR-015).
   *
   * @param userId user ID from the JWT {@code sub} claim
   * @param file the uploaded export in one of the supported formats
   * @param choices the member's choices, {@link HangarImportChoicesDto#NONE} on a first import
   * @return import statistics, the unmatched names, the ambiguous names with their options and what
   *     the upload and the reconcile tell of loaners
   * @throws BadRequestException if the file is empty, unreadable, or in an unknown format
   * @throws NotFoundException if the user is not found
   */
  @Transactional
  public @NotNull FleetviewImportResponseDto importShips(
      @NotNull UUID userId, @NotNull MultipartFile file, @NotNull HangarImportChoicesDto choices) {
    if (file.isEmpty()) {
      throw new BadRequestException("The uploaded file is empty.");
    }

    FleetExportParser.FleetExport export = FleetExportParser.parse(objectMapper, file);
    List<FleetExportParser.FleetImportEntry> entries = export.entries();

    memberLoaners.lock(userId);
    User user = Entities.require(userRepository.findPlainById(userId), "User not found");

    Map<UUID, List<Ship>> hangarByTypeId = new HashMap<>();
    if (!entries.isEmpty()) {
      for (Ship ship : shipRepository.lockAllOwnedByOrderById(userId)) {
        if (ship.isLoaner() || ship.effectiveOrigin() == ShipOrigin.IN_GAME) {
          continue;
        }
        hangarByTypeId
            .computeIfAbsent(ship.getShipType().getId(), _ -> new ArrayList<>())
            .add(ship);
      }
    }

    ShipTypeMatcher.ShipTypeIndex index =
        ShipTypeMatcher.buildIndex(importableShipTypes(hangarByTypeId.keySet()));

    ImportEntryResolver.Resolution resolution =
        ImportEntryResolver.resolve(entries, index, hangarByTypeId.keySet(), choices.choices());
    PossibleLoanerEntries.SetAside setAside =
        importLoaners.setAside(export, resolution.entriesByShipType(), choices.importAsOwned());

    Set<String> skippedShips = new LinkedHashSet<>(resolution.unmatched());
    ImportTally tally = new ImportTally();
    setAside
        .remaining()
        .forEach((shipTypeId, typeEntries) ->
            importType(
                user,
                Objects.requireNonNull(resolution.shipTypes().get(shipTypeId)),
                typeEntries,
                hangarByTypeId.getOrDefault(shipTypeId, List.of()),
                tally,
                skippedShips));

    List<AmbiguousShipDto> ambiguousShips = resolution.ambiguous();
    boolean changed = tally.created > 0 || tally.updated > 0;
    LoanerReconcile reconciled = LoanerReconcile.NONE;
    if (changed) {
      unitLiveSync.shipsChanged(new ArrayList<>(tally.affectedUnits));
      reconciled = memberLoaners.settle(userId, LoanerTrigger.IMPORT);
    }
    ImportLoaners.Findings loaners =
        importLoaners.findings(
            userId,
            setAside,
            resolution.shipTypes(),
            reconciled.addedFor(userId),
            tally.unexplained(hangarByTypeId.values()));
    log.info(
        "Hangar import for user {}: imported={}, updated={}, alreadyPresent={}, skipped={},"
            + " ambiguous={}, possibleLoaners={}, formerLoaners={}, loanersAdded={}",
        userId,
        tally.created,
        tally.updated,
        tally.alreadyPresent,
        skippedShips.size(),
        ambiguousShips.size(),
        loaners.possibleLoaners().size(),
        loaners.formerLoaners().size(),
        loaners.loanersAdded().size());

    if (changed) {
      auditRecorder.record(
          HangarAuditEventType.HANGAR_IMPORTED,
          null,
          null,
          userId,
          AuditDetails.of("created", tally.created)
              .with("updated", tally.updated)
              .with("alreadyPresent", tally.alreadyPresent)
              .with("unmatched", skippedShips.size())
              .with("ambiguous", ambiguousShips.size())
              .with("possibleLoaners", loaners.possibleLoaners().size())
              .with("possibleLoanersOwned", loaners.importedAsOwned())
              .with("formerLoaners", loaners.formerLoaners().size())
              .with("loanersAdded", loaners.loanersAdded().size()));
    }

    return new FleetviewImportResponseDto(
        tally.created,
        skippedShips.size(),
        tally.alreadyPresent,
        List.copyOf(skippedShips),
        List.of(),
        tally.updated,
        ambiguousShips,
        loaners.possibleLoaners(),
        loaners.formerLoaners(),
        loaners.loanersAdded());
  }

  /**
   * Matches the entries of one ship type to the member's ships of it and creates a ship for each
   * entry left over, or reports it when the type adds no ships (REQ-P4K-080).
   *
   * @param user the importing member
   * @param shipType the resolved ship type
   * @param entries the type's entries, in upload order
   * @param held the member's importable ships of the type, in ascending id order
   * @param tally the running counts
   * @param skippedShips collects the names of the entries no ship could be created for
   */
  private void importType(
      @NotNull User user,
      @NotNull ShipType shipType,
      @NotNull List<FleetExportParser.FleetImportEntry> entries,
      @NotNull List<Ship> held,
      @NotNull ImportTally tally,
      @NotNull Set<String> skippedShips) {
    List<Ship> pool = new ArrayList<>(held);
    List<FleetExportParser.FleetImportEntry> toCreate = new ArrayList<>();
    for (FleetExportParser.FleetImportEntry entry : matchByPledgeId(entries, pool, tally)) {
      Predicate<Ship> eligible = entry.pledge() != null ? s -> s.getPledgeId() == null : _ -> true;
      Ship claimed =
          takeFirst(pool, eligible.and(s -> Objects.equals(s.getInsurance(), entry.insurance())));
      if (claimed == null) {
        claimed = takeFirst(pool, eligible);
      }
      if (claimed == null) {
        toCreate.add(entry);
      } else {
        tally.matched(claimed, applyImported(claimed, entry));
      }
    }
    if (!OfferedShipTypes.isHoldable(shipType)) {
      toCreate.forEach(entry -> skippedShips.add(entry.name()));
      return;
    }
    for (FleetExportParser.FleetImportEntry entry : toCreate) {
      createShip(user, shipType, entry, tally);
    }
    if (!toCreate.isEmpty()) {
      log.info(
          "Hangar import: created {} ship(s) of type '{}' for user {}",
          toCreate.size(),
          shipType.getName(),
          user.getId());
    }
  }

  /**
   * Returns the ship types an import may resolve an entry to: those a member may hold, concept
   * ships included, and those the member's importable hangar ships already have, which an entry may
   * update but never add another ship of (REQ-P4K-080, REQ-HANGAR-019).
   *
   * @param heldShipTypeIds the ship types of the member's importable hangar ships
   * @return the ship types the import's lookup index holds
   */
  private @NotNull List<ShipType> importableShipTypes(@NotNull Set<UUID> heldShipTypeIds) {
    return shipTypeRepository.findAll().stream()
        .filter(shipType ->
            OfferedShipTypes.isHoldable(shipType) || heldShipTypeIds.contains(shipType.getId()))
        .toList();
  }

  /**
   * Matches every entry carrying a pledge id to an unmatched ship of the same pledge id.
   *
   * @param entries the entries of one ship type
   * @param pool the not yet matched hangar ships of that type; matched ships are removed
   * @param tally the running counts
   * @return the entries left unmatched, in upload order
   */
  private @NotNull List<FleetExportParser.FleetImportEntry> matchByPledgeId(
      @NotNull List<FleetExportParser.FleetImportEntry> entries,
      @NotNull List<Ship> pool,
      @NotNull ImportTally tally) {
    List<FleetExportParser.FleetImportEntry> unplaced = new ArrayList<>();
    for (FleetExportParser.FleetImportEntry entry : entries) {
      FleetExportParser.PledgeInfo pledge = entry.pledge();
      Ship matched =
          pledge == null ? null : takeFirst(pool, s -> pledge.pledgeId().equals(s.getPledgeId()));
      if (matched == null) {
        unplaced.add(entry);
      } else {
        tally.matched(matched, applyImported(matched, entry));
      }
    }
    return unplaced;
  }

  /**
   * Creates one ship for an entry with its insurance, name and pledge data.
   *
   * @param user the owner
   * @param shipType the resolved ship type
   * @param entry the upload entry
   * @param tally the running counts, which also cache the owning org unit
   */
  private void createShip(
      @NotNull User user,
      @NotNull ShipType shipType,
      @NotNull FleetExportParser.FleetImportEntry entry,
      @NotNull ImportTally tally) {
    if (!tally.owningOrgUnitResolved) {
      tally.owningOrgUnit = orgUnitStampingService.resolveOrgUnitForImport(user);
      tally.owningOrgUnitResolved = true;
    }
    Ship ship = new Ship();
    ship.setOwner(user);
    ship.setOwningOrgUnit(tally.owningOrgUnit);
    ship.setShipType(shipType);
    ship.setInsurance(
        entry.insurance() != null ? entry.insurance() : FleetExportParser.DEFAULT_INSURANCE);
    ship.setFitted(false);
    ship.setName(entry.individualName());
    ship.setOrigin(ShipOrigin.PLEDGE);
    applyImported(ship, entry);
    shipRepository.save(ship);
    tally.created++;
    tally.affectedUnits.add(tally.owningOrgUnit);
  }

  /**
   * Locks a ship's origin to {@code PLEDGE} and writes an entry's pledge data onto it; values the
   * entry does not carry stay as they are. None of them is part of the ship's version (ADR-0295).
   *
   * @param ship the ship to update
   * @param entry the upload entry
   * @return {@code true} when a stored value changed
   */
  static boolean applyImported(
      @NotNull Ship ship, @NotNull FleetExportParser.FleetImportEntry entry) {
    boolean changed = false;
    if (!ship.isOriginLocked()) {
      ship.setOriginLocked(true);
      changed = true;
    }
    FleetExportParser.PledgeInfo pledge = entry.pledge();
    if (pledge == null) {
      return changed;
    }
    if (!pledge.pledgeId().equals(ship.getPledgeId())) {
      ship.setPledgeId(pledge.pledgeId());
      changed = true;
    }
    if (!Objects.equals(pledge.pledgeDate(), ship.getPledgeDate())) {
      ship.setPledgeDate(pledge.pledgeDate());
      changed = true;
    }
    if (!sameAmount(pledge.pledgeCost(), ship.getPledgeCost())) {
      ship.setPledgeCost(pledge.pledgeCost());
      changed = true;
    }
    if (!Objects.equals(pledge.pledgeCostCurrency(), ship.getPledgeCostCurrency())) {
      ship.setPledgeCostCurrency(pledge.pledgeCostCurrency());
      changed = true;
    }
    if (!Objects.equals(pledge.meltable(), ship.getMeltable())) {
      ship.setMeltable(pledge.meltable());
      changed = true;
    }
    if (!Objects.equals(pledge.giftable(), ship.getGiftable())) {
      ship.setGiftable(pledge.giftable());
      changed = true;
    }
    return changed;
  }

  /**
   * Compares two amounts by value, so {@code 5.0} equals {@code 5.00}.
   *
   * @param a the first amount, or {@code null}
   * @param b the second amount, or {@code null}
   * @return {@code true} when both are {@code null} or numerically equal
   */
  private static boolean sameAmount(@Nullable BigDecimal a, @Nullable BigDecimal b) {
    if (a == null || b == null) {
      return a == null && b == null;
    }
    return a.compareTo(b) == 0;
  }

  /**
   * Removes and returns the first ship of the pool that the predicate accepts.
   *
   * @param pool the candidate ships, in ascending id order
   * @param accept the condition
   * @return the removed ship, or {@code null} when none qualifies
   */
  private static @Nullable Ship takeFirst(
      @NotNull List<Ship> pool, @NotNull Predicate<Ship> accept) {
    for (Iterator<Ship> it = pool.iterator(); it.hasNext(); ) {
      Ship ship = it.next();
      if (accept.test(ship)) {
        it.remove();
        return ship;
      }
    }
    return null;
  }

  /**
   * Running counts of one import, the hangar ships its entries matched and the org units whose
   * overview it changed.
   */
  private static final class ImportTally {
    private int created;
    private int updated;
    private int alreadyPresent;
    private final Set<@Nullable OrgUnit> affectedUnits = new HashSet<>();
    private final Set<UUID> matchedShipIds = new HashSet<>();
    private @Nullable OrgUnit owningOrgUnit;
    private boolean owningOrgUnitResolved;

    /**
     * Counts a matched hangar ship.
     *
     * @param ship the matched ship
     * @param changed whether the import changed one of its values
     */
    void matched(@NotNull Ship ship, boolean changed) {
      alreadyPresent++;
      matchedShipIds.add(ship.getId());
      if (changed) {
        updated++;
        affectedUnits.add(ship.getOwningOrgUnit());
      }
    }

    /**
     * Lists the hangar ships no entry matched.
     *
     * @param hangar the member's importable ships by type, as the run read them
     * @return those no entry matched
     */
    @NotNull
    List<Ship> unexplained(@NotNull Collection<List<Ship>> hangar) {
      return hangar.stream()
          .flatMap(List::stream)
          .filter(ship -> !matchedShipIds.contains(ship.getId()))
          .toList();
    }
  }
}
