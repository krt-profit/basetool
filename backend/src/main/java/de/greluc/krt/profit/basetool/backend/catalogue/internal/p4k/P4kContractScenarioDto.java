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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A contract scenario of the catalogue ({@code contractScenarios}): the reward tiers a faction's
 * scenario progress unlocks, each tier naming the blueprint pools it rewards from (REQ-P4K-109).
 *
 * @param guid the Record GUID
 * @param className the Record name, e.g. {@code RoX_ScenarioProgress}
 * @param recordPath the record path without {@code .xml}
 * @param identityOrigin the origin of the GUID, the class name and the record path
 * @param factionTiers the reward tiers per faction, in the catalogue's order; {@code null} when the
 *     catalogue states no list
 */
public record P4kContractScenarioDto(
    @Nullable String guid,
    @Nullable String className,
    @Nullable String recordPath,
    @NotNull P4kValueOrigin identityOrigin,
    @Nullable List<FactionTiers> factionTiers)
    implements P4kRecord {

  /**
   * Copies the list.
   *
   * @param guid the Record GUID
   * @param className the Record name
   * @param recordPath the record path
   * @param identityOrigin the identity's origin
   * @param factionTiers the reward tiers per faction, or {@code null}
   */
  public P4kContractScenarioDto {
    factionTiers = factionTiers == null ? null : List.copyOf(factionTiers);
  }

  /**
   * Returns no name: a scenario has none.
   *
   * @return {@code null}
   */
  @Override
  @Nullable
  public P4kLocalisedText name() {
    return null;
  }

  /**
   * The reward tiers one faction's progress unlocks.
   *
   * @param factionGuid the GUID of the faction
   * @param factionReputationGuid the GUID of the faction reputation
   * @param pointsAsPercent whether the points count as a percentage
   * @param progressions the progressions in the catalogue's order
   * @param origin the strictest origin of the faction's own values
   */
  public record FactionTiers(
      @Nullable String factionGuid,
      @Nullable String factionReputationGuid,
      @Nullable Boolean pointsAsPercent,
      @NotNull List<Progression> progressions,
      @NotNull P4kValueOrigin origin) {

    /**
     * Copies the list.
     *
     * @param factionGuid the faction's GUID
     * @param factionReputationGuid the faction reputation's GUID
     * @param pointsAsPercent whether the points count as a percentage
     * @param progressions the progressions
     * @param origin the origin
     */
    public FactionTiers {
      progressions = List.copyOf(progressions);
    }
  }

  /**
   * One progression of a faction's reward tiers.
   *
   * @param completionType how progress is counted, e.g. {@code CompletionType_GlobalProgression}
   * @param minMultiplierThreshold the lowest multiplier that counts
   * @param tiers the tiers in the catalogue's order
   * @param origin the strictest origin of the progression's own values
   */
  public record Progression(
      @Nullable String completionType,
      @Nullable Double minMultiplierThreshold,
      @NotNull List<Tier> tiers,
      @NotNull P4kValueOrigin origin) {

    /**
     * Copies the list.
     *
     * @param completionType the completion type
     * @param minMultiplierThreshold the multiplier threshold
     * @param tiers the tiers
     * @param origin the origin
     */
    public Progression {
      tiers = List.copyOf(tiers);
    }
  }

  /**
   * One reward tier.
   *
   * @param minPoints the points the tier needs
   * @param globalPointsMultiplier the multiplier of the global points
   * @param badgeToAward the badge the tier awards, {@code None} for none
   * @param blueprintPoolGuids the GUIDs of the blueprint pools the tier rewards from, in the
   *     catalogue's order
   * @param origin the strictest origin of the tier's values
   */
  public record Tier(
      @Nullable Long minPoints,
      @Nullable Long globalPointsMultiplier,
      @Nullable String badgeToAward,
      @NotNull List<String> blueprintPoolGuids,
      @NotNull P4kValueOrigin origin) {

    /**
     * Copies the list.
     *
     * @param minPoints the points
     * @param globalPointsMultiplier the multiplier
     * @param badgeToAward the badge
     * @param blueprintPoolGuids the pool GUIDs
     * @param origin the origin
     */
    public Tier {
      blueprintPoolGuids = List.copyOf(blueprintPoolGuids);
    }
  }
}
