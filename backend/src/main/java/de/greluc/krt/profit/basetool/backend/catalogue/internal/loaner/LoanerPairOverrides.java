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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.loaner;

import de.greluc.krt.profit.basetool.backend.audit.api.AuditDetails;
import de.greluc.krt.profit.basetool.backend.audit.api.AuditRecorder;
import de.greluc.krt.profit.basetool.backend.audit.api.CatalogueAuditEventType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ConceptShips;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantOutcome;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerGrantTrigger;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPair;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPairOverrideRefusedException;
import de.greluc.krt.profit.basetool.backend.catalogue.api.LoanerPairOverrideRefusedException.Reason;
import de.greluc.krt.profit.basetool.backend.catalogue.api.PossibleLoanerTypes;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipTypeRepository;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.CatalogueTriggerEffects;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.LoanerGrantsLock;
import de.greluc.krt.profit.basetool.backend.kernel.OptimisticLock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * An administrator's override of a loaner pair (REQ-HANGAR-038): *Automatic*, *Grant* or *Do not
 * grant*, keyed on ship types. Each write takes the loaner-grants lock, checks the pair's own
 * counter and the entry checks, is a catalogue trigger that brings the members' loaners in line at
 * once (REQ-HANGAR-036) and tells the open matrix pages once it commits, and records its act in the
 * {@code CATALOGUE} audit area.
 */
@Service
@RequiredArgsConstructor
public class LoanerPairOverrides {

  private final LoanerPairOverrideRepository overrides;
  private final ShipTypeRepository shipTypes;
  private final LoanerGrantsLock grantsLock;
  private final PossibleLoanerTypes appliedPairs;
  private final CatalogueTriggerEffects triggerEffects;
  private final AuditRecorder auditRecorder;

  /**
   * Sets a pair's override. Setting {@link LoanerPairSetting#AUTOMATIC} clears it; a write that
   * repeats the pair's setting changes and records nothing.
   *
   * @param shipTypeId the granting type
   * @param loanerTypeId the loaner type
   * @param setting what the administrator sets for the pair
   * @param expectedVersion the pair's counter the administrator last saw, {@code null} for a pair
   *     the page showed as never set
   * @return the pair after the write, with what it did to the members' loaners
   * @throws ObjectOptimisticLockingFailureException when the counter is stale
   * @throws LoanerPairOverrideRefusedException when a type is unknown or the write breaks an entry
   *     check
   */
  @Transactional
  public @NotNull LoanerPairWriteResultDto set(
      @NotNull UUID shipTypeId,
      @NotNull UUID loanerTypeId,
      @NotNull LoanerPairSetting setting,
      @Nullable Long expectedVersion) {
    grantsLock.lock();
    LoanerPair pair = new LoanerPair(shipTypeId, loanerTypeId);
    LoanerPairOverride override =
        overrides.findByShipTypeIdAndLoanerTypeId(shipTypeId, loanerTypeId).orElse(null);
    if (override == null) {
      if (expectedVersion != null) {
        OptimisticLock.checkRequired(null, expectedVersion, LoanerPairOverride.class, pair);
      }
    } else {
      OptimisticLock.check(
          override.getVersion(), expectedVersion, LoanerPairOverride.class, override.getId());
    }
    ShipType shipType = shipType(shipTypeId, loanerTypeId);
    ShipType loanerType = shipType(loanerTypeId, shipTypeId);
    LoanerPairSetting before =
        override == null ? LoanerPairSetting.AUTOMATIC : override.getSetting();
    if (before == setting) {
      return result(pair, setting, override, LoanerGrantOutcome.NONE);
    }
    check(pair, setting, shipType, loanerType);
    if (override == null) {
      override = overrides.save(LoanerPairOverride.of(pair, setting));
    } else {
      override.change(setting);
    }
    overrides.flush();
    LoanerGrantOutcome loaners = triggerEffects.settle(LoanerGrantTrigger.PAIR_OVERRIDE);
    auditRecorder.record(
        setting == LoanerPairSetting.AUTOMATIC
            ? CatalogueAuditEventType.CATALOGUE_LOANER_PAIR_OVERRIDE_CLEARED
            : CatalogueAuditEventType.CATALOGUE_LOANER_PAIR_OVERRIDE_SET,
        override.getId(),
        shipType.getName() + " → " + loanerType.getName(),
        null,
        loaners.addTo(
            AuditDetails.of("shipType", shipTypeId)
                .with("loanerType", loanerTypeId)
                .with("from", before.name())
                .with("to", setting.name())));
    return result(pair, setting, override, loaners);
  }

  /**
   * Applies the entry checks of a setting.
   *
   * @param pair the granting type and the loaner type being set
   * @param setting the setting asked for
   * @param shipType the granting type
   * @param loanerType the loaner type
   * @throws LoanerPairOverrideRefusedException when the setting breaks one
   */
  private void check(
      @NotNull LoanerPair pair,
      @NotNull LoanerPairSetting setting,
      @NotNull ShipType shipType,
      @NotNull ShipType loanerType) {
    boolean named = appliedPairs.possibleLoaners(List.of(pair.shipTypeId())).contains(pair);
    Reason refusal =
        switch (setting) {
          case AUTOMATIC -> null;
          case GRANT -> grantRefusal(named, shipType, loanerType);
          case DO_NOT_GRANT -> named ? null : Reason.NOT_NAMED_BY_ARTICLE;
        };
    if (refusal != null) {
      throw new LoanerPairOverrideRefusedException(refusal);
    }
  }

  /**
   * Applies the entry checks of *Grant*.
   *
   * @param named whether the applied revision names the pair
   * @param shipType the granting type
   * @param loanerType the loaner type
   * @return the check the setting breaks, or {@code null} when it passes
   */
  private static @Nullable Reason grantRefusal(
      boolean named, @NotNull ShipType shipType, @NotNull ShipType loanerType) {
    if (named) {
      return Reason.NAMED_BY_ARTICLE;
    }
    if (!ConceptShips.isConceptShip(shipType)) {
      return Reason.NOT_A_CONCEPT_SHIP;
    }
    return LoanerTargets.qualifies(loanerType) ? null : Reason.NOT_A_LOANER_TARGET;
  }

  /**
   * Loads one side of the pair.
   *
   * @param id the ship type
   * @param other the other side's ship type
   * @return the ship type
   * @throws LoanerPairOverrideRefusedException when it is unknown or both sides are the same type
   */
  private @NotNull ShipType shipType(@NotNull UUID id, @NotNull UUID other) {
    if (id.equals(other)) {
      throw new LoanerPairOverrideRefusedException(Reason.UNKNOWN_PAIR);
    }
    return shipTypes
        .findById(id)
        .orElseThrow(() -> new LoanerPairOverrideRefusedException(Reason.UNKNOWN_PAIR));
  }

  /**
   * Builds the write's answer.
   *
   * @param pair the granting type and the loaner type written
   * @param setting its setting now
   * @param override its override, or {@code null} while it was never set
   * @param loaners what the write did to the members' loaners
   * @return the answer
   */
  private static @NotNull LoanerPairWriteResultDto result(
      @NotNull LoanerPair pair,
      @NotNull LoanerPairSetting setting,
      @Nullable LoanerPairOverride override,
      @NotNull LoanerGrantOutcome loaners) {
    return new LoanerPairWriteResultDto(
        pair.shipTypeId(),
        pair.loanerTypeId(),
        setting,
        override == null ? null : override.getVersion(),
        LoanerEffectDto.of(loaners));
  }
}
