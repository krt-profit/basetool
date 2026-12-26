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

package de.greluc.krt.profit.basetool.backend.mission.internal;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.MissionAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobTypeArchetype;
import de.greluc.krt.profit.basetool.backend.catalogue.api.JobTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.api.OfferedShipTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeNotOfferedException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.hangar.api.Ship;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipLockWait;
import de.greluc.krt.profit.basetool.backend.hangar.api.ShipRepository;
import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.identity.api.UserRepository;
import de.greluc.krt.profit.basetool.backend.kernel.DuplicateEntityException;
import de.greluc.krt.profit.basetool.backend.kernel.Entities;
import de.greluc.krt.profit.basetool.backend.kernel.NotFoundException;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import de.greluc.krt.profit.basetool.backend.kernel.StringNormalization;
import de.greluc.krt.profit.basetool.backend.mission.api.Mission;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionCrew;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionParticipant;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionRepository;
import de.greluc.krt.profit.basetool.backend.mission.api.MissionUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages a mission's {@link MissionUnit}s and their {@link MissionCrew}s.
 *
 * <p>Units and crews are locked per row and never save the mission, so their edits never collide
 * with other mission sections. Updates check the client-echoed {@code expectedVersion} via {@link
 * OptimisticLock#checkOptionalClient}, because a full-form rewrite never trips the entity
 * {@code @Version}. Every edit runs through {@link MissionEditor} behind the manage gate.
 */
@Service
@RequiredArgsConstructor
public class MissionStructureService {

  /** Repository for the mission aggregate root (fetch-or-throw). */
  private final MissionRepository missionRepository;

  /** Repository used to persist a newly added / edited {@link MissionUnit}. */
  private final MissionUnitRepository missionUnitRepository;

  /** Repository used to persist a newly added / edited {@link MissionCrew}. */
  private final MissionCrewRepository missionCrewRepository;

  /** Repository used to resolve and validate a unit's assigned {@link Ship}. */
  private final ShipRepository shipRepository;

  /** Bounds the wait for the ship a unit write assigns. */
  private final ShipLockWait shipLockWait;

  /** Repository used to resolve a unit's {@link ShipType}. */
  private final ShipTypeRepository shipTypeRepository;

  /** Repository used to resolve and archetype-check the crew {@link JobType}s. */
  private final JobTypeRepository jobTypeRepository;

  /** Repository used to resolve a unit's optional explicit responsible {@link User}. */
  private final UserRepository userRepository;

  /** Runs the load, manage gate and audit of every unit and crew edit. */
  private final MissionEditor missionEditor;

  /** Publishes the mission notifications (REQ-MISSION-021…029). */
  private final MissionNotificationPublisher notificationPublisher;

  /** Takes the owner's loadout choice back when a unit gets another ship. */
  private final MissionChosenLoadouts chosenLoadouts;

  /**
   * Adds a unit (top-level team grouping) to a mission.
   *
   * <p>At least one of name, ship or ship type must be present; a blank name is derived from the
   * ship or ship type. A ship type chosen without a ship must be one the pickers offer, and a ship
   * of a concept type is refused (REQ-P4K-080).
   */
  @Transactional
  public Mission addUnitToMission(
      @NotNull UUID missionId,
      String name,
      UUID shipTypeId,
      UUID shipId,
      boolean highValueUnit,
      Double frequency,
      UUID responsibleUserId,
      String note) {
    return missionEditor.edit(
        missionId,
        MissionGate.MANAGE,
        mission ->
            appendUnit(
                mission,
                new UnitAttributes(
                    name, shipTypeId, shipId, highValueUnit, frequency, responsibleUserId, note)));
  }

  /**
   * Appends a unit plan to a new mission in the create transaction and records the unit addition.
   *
   * @param mission the managed, already-persisted mission
   * @param unit the submitted unit planning values
   */
  @Transactional(propagation = Propagation.MANDATORY)
  public void addUnitAtCreate(@NotNull Mission mission, @NotNull MissionTemplatePlan.Unit unit) {
    MissionEdit edit =
        appendUnit(
            mission,
            new UnitAttributes(
                unit.name(),
                unit.shipTypeId(),
                null,
                unit.highValueUnit(),
                unit.frequency(),
                null,
                unit.note()));
    missionEditor.audit(mission, edit);
  }

  /**
   * The editable attributes of one unit.
   *
   * @param name display name, blank derives from ship / ship type
   * @param shipTypeId ship type, or {@code null}
   * @param shipId ship, or {@code null}
   * @param highValueUnit high-value-unit flag
   * @param frequency comms frequency (100.00–999.99), or {@code null}
   * @param responsibleUserId explicit responsible person, or {@code null}
   * @param note free-text planning note
   */
  private record UnitAttributes(
      @Nullable String name,
      @Nullable UUID shipTypeId,
      @Nullable UUID shipId,
      boolean highValueUnit,
      @Nullable Double frequency,
      @Nullable UUID responsibleUserId,
      @Nullable String note) {}

  private MissionEdit appendUnit(@NotNull Mission mission, @NotNull UnitAttributes attributes) {
    final String name = attributes.name();
    final UUID shipTypeId = attributes.shipTypeId();
    final UUID shipId = attributes.shipId();
    final Double frequency = attributes.frequency();
    final UUID responsibleUserId = attributes.responsibleUserId();

    MissionUnit missionUnit = new MissionUnit();
    final Ship assignedShip = shipId == null ? null : lockShip(shipId);

    if (shipTypeId != null) {
      ShipType shipType =
          Entities.require(shipTypeRepository.findById(shipTypeId), "ShipType not found");
      missionUnit.setShipType(
          shipId == null ? OfferedShipTypes.requireOffered(shipType) : shipType);
    } else {
      missionUnit.setShipType(null);
    }

    if (assignedShip != null) {
      Ship ship = requireFlyableOrCurrent(assignedShip, null);
      if (shipTypeId != null && !ship.getShipType().getId().equals(shipTypeId)) {
        throw new IllegalArgumentException("Ship does not match the specified ShipType");
      }
      if (!isOwnerRegisteredParticipant(mission, ship)) {
        throw new IllegalArgumentException(
            "Ship owner is not a registered participant of the mission");
      }
      missionUnit.setShip(ship);
      if (shipTypeId == null) {
        missionUnit.setShipType(ship.getShipType());
      }
    }

    missionUnit.setName(resolveUnitName(name, missionUnit));
    missionUnit.setResponsibleUser(resolveResponsibleUser(responsibleUserId));
    if (responsibleUserId != null) {
      notificationPublisher.responsibilityAssigned(mission, responsibleUserId, "UNIT_RESPONSIBLE");
    }
    missionUnit.setNote(StringNormalization.trimToNull(attributes.note()));
    missionUnit.setHighValueUnit(attributes.highValueUnit());

    missionUnit.setFrequency(MissionUnitFrequency.normalize(frequency));

    mission.addAssignedUnit(missionUnit);
    missionUnitRepository.save(missionUnit);
    if (missionUnit.getShip() != null) {
      notificationPublisher.shipAssigned(mission, missionUnit, missionUnit.getShip());
    }
    return MissionEdit.audited(
        MissionAuditEventType.MISSION_UNIT_ADDED, AuditDetails.of("unit", missionUnit.getId()));
  }

  /**
   * Resolves the stored unit name: a non-blank caller value, otherwise the ship's hangar name or
   * the ship type's name, which is also what a loaner gives, having no name of its own.
   *
   * @param name the caller-submitted display name (nullable/blank)
   * @param unit the unit with {@code ship} / {@code shipType} already resolved
   * @return the effective non-blank name to store
   * @throws IllegalArgumentException when neither a name nor a ship / ship type is present
   */
  private static String resolveUnitName(@Nullable String name, MissionUnit unit) {
    if (name != null && !name.isBlank()) {
      return name.trim();
    }
    if (unit.getShip() != null && unit.getShip().getName() != null) {
      return unit.getShip().getName();
    }
    if (unit.getShipType() != null) {
      return unit.getShipType().getName();
    }
    throw new IllegalArgumentException(
        "Unit needs a display name or a ship / ship type to derive one from");
  }

  /**
   * Resolves the optional explicit responsible person of a unit.
   *
   * @param responsibleUserId the user id, or {@code null} for no explicit responsible
   * @return the resolved user or {@code null}
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the id is unknown
   */
  @Contract("null -> null")
  @Nullable
  private User resolveResponsibleUser(@Nullable UUID responsibleUserId) {
    if (responsibleUserId == null) {
      return null;
    }
    return Entities.require(
        userRepository.findById(responsibleUserId), "Responsible user not found");
  }

  /**
   * Updates a unit from the edit form, rejecting a stale {@code expectedVersion} with a 409; only
   * the unit row is written. A ship type chosen without a ship must be the unit's current one or
   * one the pickers offer, and a ship of a concept type must be the unit's current ship
   * (REQ-P4K-080).
   *
   * @param missionId owning mission
   * @param unitId the unit to update
   * @param expectedVersion the {@code MissionUnit.@Version} the client last saw, or {@code null} to
   *     skip the check
   * @param name new display name (blank derives from ship / ship type)
   * @param shipTypeId new ship type, or {@code null}
   * @param shipId new ship, or {@code null}
   * @param highValueUnit new high-value-unit flag
   * @param frequency new comms frequency (100.00–999.99), or {@code null}
   * @param responsibleUserId explicit responsible person, or {@code null}
   * @param note free-text planning note
   * @return the owning mission, its {@code @Version} unchanged
   */
  @Transactional
  public Mission updateMissionUnit(
      @NotNull UUID missionId,
      @NotNull UUID unitId,
      Long expectedVersion,
      String name,
      UUID shipTypeId,
      UUID shipId,
      boolean highValueUnit,
      Double frequency,
      UUID responsibleUserId,
      String note) {
    return missionEditor.edit(
        missionId,
        MissionGate.MANAGE,
        mission ->
            rewriteUnit(
                mission,
                unitId,
                expectedVersion,
                new UnitAttributes(
                    name, shipTypeId, shipId, highValueUnit, frequency, responsibleUserId, note)));
  }

  private MissionEdit rewriteUnit(
      @NotNull Mission mission,
      @NotNull UUID unitId,
      Long expectedVersion,
      @NotNull UnitAttributes attributes) {
    final UUID shipTypeId = attributes.shipTypeId();
    final UUID shipId = attributes.shipId();
    final Double frequency = attributes.frequency();
    final UUID responsibleUserId = attributes.responsibleUserId();

    MissionUnit missionUnit =
        Entities.require(
            mission.getAssignedUnits().stream().filter(u -> u.getId().equals(unitId)).findFirst(),
            "MissionUnit not found");

    OptimisticLock.checkOptionalClient(
        missionUnit.getVersion(), expectedVersion, MissionUnit.class, unitId);

    final Ship previousShip = missionUnit.getShip();
    final Ship assignedShip = shipId == null ? null : lockShip(shipId);
    missionUnit.setHighValueUnit(attributes.highValueUnit());
    final UUID previousResponsible =
        missionUnit.getResponsibleUser() == null ? null : missionUnit.getResponsibleUser().getId();
    missionUnit.setResponsibleUser(resolveResponsibleUser(responsibleUserId));
    if (responsibleUserId != null && !responsibleUserId.equals(previousResponsible)) {
      notificationPublisher.responsibilityAssigned(mission, responsibleUserId, "UNIT_RESPONSIBLE");
    }
    missionUnit.setNote(StringNormalization.trimToNull(attributes.note()));

    if (shipTypeId != null) {
      ShipType shipType =
          Entities.require(shipTypeRepository.findById(shipTypeId), "ShipType not found");
      missionUnit.setShipType(
          shipId == null
              ? OfferedShipTypes.requireOfferedOrCurrent(shipType, missionUnit.getShipType())
              : shipType);
    } else {
      missionUnit.setShipType(null);
    }

    if (assignedShip != null) {
      Ship ship = requireFlyableOrCurrent(assignedShip, previousShip);
      if (shipTypeId != null && !ship.getShipType().getId().equals(shipTypeId)) {
        throw new IllegalArgumentException("Ship does not match the specified ShipType");
      }
      boolean alreadyAssignedInMission =
          mission.getAssignedUnits().stream()
              .map(MissionUnit::getShip)
              .filter(Objects::nonNull)
              .anyMatch(assigned -> assigned.getId().equals(shipId));
      if (!alreadyAssignedInMission && !isOwnerRegisteredParticipant(mission, ship)) {
        throw new IllegalArgumentException(
            "Ship owner is not a registered participant of the mission");
      }
      missionUnit.setShip(ship);
      if (shipTypeId == null) {
        missionUnit.setShipType(ship.getShipType());
      }
    } else {
      missionUnit.setShip(null);
    }

    missionUnit.setName(resolveUnitName(attributes.name(), missionUnit));

    missionUnit.setFrequency(MissionUnitFrequency.normalize(frequency));

    missionUnitRepository.save(missionUnit);
    announceShipChange(mission, missionUnit, previousShip);
    return MissionEdit.audited(
        MissionAuditEventType.MISSION_UNIT_UPDATED, AuditDetails.of("unit", unitId));
  }

  /**
   * Tells the owners when a unit's ship changed (REQ-HANGAR-005): the new ship's owner hears that
   * the ship was assigned, the former ship's owner loses the assignment notice. The loadout chosen
   * for the former ship goes (REQ-MISSION-040).
   *
   * @param mission the managed mission
   * @param unit the unit after the update
   * @param previousShip the unit's ship before the update, or {@code null}
   */
  private void announceShipChange(
      @NotNull Mission mission, @NotNull MissionUnit unit, @Nullable Ship previousShip) {
    final Ship current = unit.getShip();
    if (Objects.equals(
        previousShip == null ? null : previousShip.getId(),
        current == null ? null : current.getId())) {
      return;
    }
    if (previousShip != null) {
      chosenLoadouts.shipLeft(unit.getId());
      notificationPublisher.shipUnassigned(unit.getId(), previousShip);
    }
    if (current != null) {
      notificationPublisher.shipAssigned(mission, unit, current);
    }
  }

  /**
   * Locks the ship a unit write assigns in share mode before its type is read, so a retype or a
   * concept mark of the ship that holds its row commits first and is read as committed; a retype
   * that comes second releases the unit after this write commits (REQ-HANGAR-006, REQ-P4K-080). The
   * ship comes back as the lock read it, also when the transaction loaded it earlier, so the unit
   * takes its committed type and a type the write names is checked against that one.
   *
   * @param shipId the ship the write assigns
   * @return the locked ship, as the lock read it
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when the ship does not
   *     exist
   * @throws de.greluc.krt.profit.basetool.backend.hangar.api.ShipsBusyException when another write
   *     held the ship past the bound
   */
  private @NotNull Ship lockShip(@NotNull UUID shipId) {
    return Entities.require(
        shipLockWait.bounded(() -> shipRepository.lockForAssignment(shipId)), "Ship not found");
  }

  /**
   * Returns the ship a unit write assigns when missions fly its type and it is no loaner its holder
   * hid, or when it is the unit's current ship, so a unit of a finished mission that keeps its
   * concept ship stays editable (REQ-P4K-080, REQ-HANGAR-044). Both marks are read from the
   * database, so a mark committed before the ship lock counts even when the transaction loaded the
   * ship's type earlier.
   *
   * @param ship the ship the write assigns
   * @param current the unit's ship before the write, or {@code null} for a new unit or none
   * @return {@code ship}
   * @throws ShipTypeNotOfferedException when the ship is of a concept type and not the unit's
   *     current ship
   * @throws IllegalArgumentException when the ship is a hidden loaner and not the unit's current
   *     ship
   */
  @Contract("_, _ -> param1")
  private @NotNull Ship requireFlyableOrCurrent(@NotNull Ship ship, @Nullable Ship current) {
    if (current != null && current.getId().equals(ship.getId())) {
      return ship;
    }
    if (shipRepository.isConceptShip(ship.getId())) {
      throw new ShipTypeNotOfferedException();
    }
    if (shipRepository.isHiddenLoaner(ship.getId())) {
      throw new IllegalArgumentException("Ship is a loaner its holder hid");
    }
    return ship;
  }

  /**
   * Tests whether the ship's owner is an account-backed participant of the mission; guest
   * participants never count.
   *
   * @param mission the mission whose participant roster is searched, never {@code null}
   * @param ship the ship whose owner is checked, never {@code null}
   * @return {@code true} if the ship's owner is a registered participant
   */
  private boolean isOwnerRegisteredParticipant(@NotNull Mission mission, @NotNull Ship ship) {
    UUID ownerId = ship.getOwner().getId();
    return mission.getParticipants().stream()
        .map(MissionParticipant::getUser)
        .filter(Objects::nonNull)
        .anyMatch(user -> user.getId().equals(ownerId));
  }

  /**
   * Collects the ships selectable for this mission's units: every ship and shown loaner held by a
   * registered participant, regardless of org unit, except concept ships, which never enter a
   * mission (REQ-P4K-080), and loaners their holders hid (REQ-HANGAR-044), plus every ship already
   * assigned to a unit, so editing a unit keeps its ship. A loaner is assigned like a ship
   * (REQ-MISSION-006).
   *
   * @param missionId the mission whose selectable unit ships are collected, never {@code null}
   * @return the deduplicated candidate ships, participant ships first
   * @throws NotFoundException when the mission id does not resolve
   */
  @NotNull
  @Transactional(readOnly = true)
  public List<Ship> getSelectableUnitShips(@NotNull UUID missionId) {
    Mission mission = Entities.require(missionRepository.findById(missionId), "Mission not found");

    Map<UUID, Ship> byId = new LinkedHashMap<>();

    Set<UUID> participantUserIds =
        mission.getParticipants().stream()
            .map(MissionParticipant::getUser)
            .filter(Objects::nonNull)
            .map(User::getId)
            .collect(Collectors.toSet());
    if (!participantUserIds.isEmpty()) {
      shipRepository.findShownByOwnerIdIn(participantUserIds).stream()
          .filter(ship -> !ConceptShips.isConceptShip(ship.getShipType()))
          .forEach(ship -> byId.put(ship.getId(), ship));
    }

    for (MissionUnit unit : mission.getAssignedUnits()) {
      Ship ship = unit.getShip();
      if (ship != null) {
        byId.putIfAbsent(ship.getId(), ship);
      }
    }

    return new ArrayList<>(byId.values());
  }

  /**
   * Removes a unit; its participants stay on the mission but lose their unit and crew assignment.
   */
  @Transactional
  public Mission removeMissionUnit(@NotNull UUID missionId, @NotNull UUID unitId) {
    return missionEditor.edit(
        missionId,
        MissionGate.MANAGE,
        mission -> {
          if (!mission.removeAssignedUnit(unitId)) {
            throw new NotFoundException("MissionUnit not found in this mission");
          }
          return MissionEdit.audited(
              MissionAuditEventType.MISSION_UNIT_REMOVED, AuditDetails.of("unit", unitId));
        });
  }

  /**
   * Adds a crew (ship-level grouping) under a unit. Crews are the second level of the participant
   * hierarchy and pin participants to a specific ship's role.
   */
  @Transactional
  public Mission addCrewToShip(
      @NotNull UUID missionId,
      @NotNull UUID missionUnitId,
      @NotNull UUID participantId,
      @NotNull Set<UUID> jobTypeIds) {
    return missionEditor.edit(
        missionId,
        MissionGate.MANAGE,
        mission -> appendCrew(mission, missionUnitId, participantId, jobTypeIds));
  }

  private MissionEdit appendCrew(
      @NotNull Mission mission,
      @NotNull UUID missionUnitId,
      @NotNull UUID participantId,
      @NotNull Set<UUID> jobTypeIds) {
    final MissionUnit missionShip =
        Entities.require(
            mission.getAssignedUnits().stream()
                .filter(ms -> ms != null && ms.getId() != null && ms.getId().equals(missionUnitId))
                .findFirst(),
            "MissionUnit not found in this mission");

    MissionParticipant participant =
        Entities.require(
            mission.getParticipants().stream()
                .filter(p -> p.getId().equals(participantId))
                .findFirst(),
            "Participant not found in this mission");

    boolean isAlreadyAssigned =
        mission.getAssignedUnits().stream()
            .flatMap(u -> u.getCrew().stream())
            .anyMatch(c -> c.getParticipant().getId().equals(participantId));

    if (isAlreadyAssigned) {
      throw new DuplicateEntityException("error.mission.crew.duplicate");
    }

    MissionCrew crew = new MissionCrew();
    crew.setParticipant(participant);

    Set<JobType> jobTypes = validateAndFetchJobTypes(jobTypeIds);

    crew.setJobTypes(jobTypes);

    missionShip.addCrew(crew);
    missionCrewRepository.save(crew);
    return MissionEdit.audited(
        MissionAuditEventType.MISSION_CREW_ADDED,
        participant.getUser() != null ? participant.getUser().getId() : null,
        AuditDetails.of("unit", missionUnitId).with("crew", crew.getId()));
  }

  /**
   * Replaces a crew's job types, rejecting a stale {@code expectedVersion} with a 409; only the
   * crew row is written.
   *
   * @param missionId owning mission
   * @param missionUnitId owning unit
   * @param crewId the crew to update
   * @param expectedVersion the {@code MissionCrew.@Version} the client last saw, or {@code null} to
   *     skip the check
   * @param jobTypeIds the full replacement set of job type ids
   * @return the owning mission, its {@code @Version} unchanged
   */
  @Transactional
  public Mission updateCrewInShip(
      @NotNull UUID missionId,
      @NotNull UUID missionUnitId,
      @NotNull UUID crewId,
      Long expectedVersion,
      @NotNull Set<UUID> jobTypeIds) {
    return missionEditor.edit(
        missionId,
        MissionGate.MANAGE,
        mission -> {
          MissionUnit missionUnit =
              Entities.require(
                  mission.getAssignedUnits().stream()
                      .filter(u -> u.getId().equals(missionUnitId))
                      .findFirst(),
                  "MissionUnit not found");
          MissionCrew crew =
              Entities.require(
                  missionUnit.getCrew().stream().filter(c -> c.getId().equals(crewId)).findFirst(),
                  "Crew member not found in this unit");
          OptimisticLock.checkOptionalClient(
              crew.getVersion(), expectedVersion, MissionCrew.class, crewId);
          crew.setJobTypes(validateAndFetchJobTypes(jobTypeIds));
          missionCrewRepository.save(crew);
          return MissionEdit.audited(
              MissionAuditEventType.MISSION_CREW_UPDATED,
              AuditDetails.of("unit", missionUnitId).with("crew", crewId));
        });
  }

  /**
   * Removes a crew. Participants assigned to the crew fall back to the parent unit's unassigned
   * slot.
   */
  @Transactional
  public Mission removeCrewFromShip(
      @NotNull UUID missionId, @NotNull UUID missionUnitId, @NotNull UUID crewId) {
    return missionEditor.edit(
        missionId,
        MissionGate.MANAGE,
        mission -> {
          MissionUnit missionUnit =
              Entities.require(
                  mission.getAssignedUnits().stream()
                      .filter(u -> u.getId().equals(missionUnitId))
                      .findFirst(),
                  "MissionUnit not found");
          if (!missionUnit.removeCrew(crewId)) {
            throw new NotFoundException("Crew member not found in this unit");
          }
          return MissionEdit.audited(
              MissionAuditEventType.MISSION_CREW_REMOVED,
              AuditDetails.of("unit", missionUnitId).with("crew", crewId));
        });
  }

  /**
   * Resolves crew job types, each of which must be of archetype {@link JobTypeArchetype#CREW}.
   *
   * @param jobTypeIds the crew job-type ids; {@code null} or empty yields an empty set
   * @return the resolved, archetype-checked job types
   * @throws de.greluc.krt.profit.basetool.backend.kernel.NotFoundException when an id is unknown
   * @throws IllegalArgumentException when a resolved job type is not of archetype {@code CREW}
   */
  @NotNull
  private Set<JobType> validateAndFetchJobTypes(Set<UUID> jobTypeIds) {
    Set<JobType> jobTypes = new HashSet<>();
    if (jobTypeIds != null && !jobTypeIds.isEmpty()) {
      for (UUID jtId : jobTypeIds) {
        JobType jt =
            Entities.require(jobTypeRepository.findById(jtId), () -> "JobType not found: " + jtId);

        if (jt.getArchetype() != JobTypeArchetype.CREW) {
          throw new IllegalArgumentException(
              "JobType " + jt.getName() + " is not of archetype CREW");
        }
        jobTypes.add(jt);
      }
    }
    return jobTypes;
  }
}
