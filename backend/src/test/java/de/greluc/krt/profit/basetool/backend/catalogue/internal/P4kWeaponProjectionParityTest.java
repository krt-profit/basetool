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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import de.greluc.krt.profit.basetool.backend.catalogue.api.BlueprintWeaponModeDto;
import de.greluc.krt.profit.basetool.backend.catalogue.api.NominalProjectile;
import de.greluc.krt.profit.basetool.backend.catalogue.api.WeaponFireModeKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemStats.FireMode;
import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The alpha and the theoretical damage per second the Basetool derives from its stored fire-mode
 * inputs equal the p4kx weapon projection's {@code alpha} and {@code nominalDps} for every {@code
 * nominalBullet} row of the reduced fixture (REQ-P4K-030, ADR-0449). The damage per second of a
 * sequence's row is that of its action alone, so the Basetool derives none from it.
 */
class P4kWeaponProjectionParityTest {

  /** The tolerance of a derived value against the projection's, relative to the value. */
  private static final double RELATIVE_TOLERANCE = 1e-9;

  /**
   * One {@code nominalBullet} row of the projection.
   *
   * @param owner the weapon's GUID
   * @param modeIndex the fire mode's slot
   * @param pellets the projectiles per discharge
   * @param fireRate the discharges per minute
   * @param alpha the projection's alpha summed over the damage channels
   * @param nominalDps the projection's damage per second summed over the damage channels
   */
  private record ProjectionRow(
      String owner, int modeIndex, int pellets, double fireRate, double alpha, double nominalDps) {}

  @Test
  void everyNominalBulletRow_matchesTheDerivedAlphaAndDamagePerSecond() {
    List<ProjectionRow> rows = projectionRows();
    assertThat(rows).isNotEmpty();
    Set<ProjectionRow> matched = new HashSet<>();

    for (P4kItemDto item :
        P4kTestCatalogues.reader()
            .read(new ByteArrayInputStream(fixture()), Long.MAX_VALUE)
            .items()) {
      for (FireMode mode : P4kItemStatExtractor.fireModes(item.stats())) {
        NominalProjectile.Values projection =
            BlueprintWeaponModeDto.projection(
                mode.kind(), mode.pellets(), mode.damagePerPellet(), mode.fireRate());
        Double alpha = projection == null ? null : NominalProjectile.total(projection.alpha());
        if (projection == null || alpha == null) {
          continue;
        }
        ProjectionRow row = rowOf(rows, item.guid(), mode);
        assertThat(alpha)
            .as("%s mode %d alpha", item.guid(), mode.modeIndex())
            .isCloseTo(row.alpha(), within(row.alpha() * RELATIVE_TOLERANCE));
        Double nominalDps = NominalProjectile.total(projection.nominalDps());
        if (mode.kind() == WeaponFireModeKind.SEQUENCE) {
          assertThat(nominalDps).as("%s mode %d DPS", item.guid(), mode.modeIndex()).isNull();
        } else {
          assertThat(nominalDps)
              .as("%s mode %d DPS", item.guid(), mode.modeIndex())
              .isCloseTo(row.nominalDps(), within(row.nominalDps() * RELATIVE_TOLERANCE));
        }
        matched.add(row);
      }
    }

    assertThat(matched).containsExactlyInAnyOrderElementsOf(rows);
  }

  /**
   * Finds the projection row an entry derives from: the weapon's row of the same mode, projectile
   * count and fire rate.
   *
   * @param rows the projection's rows
   * @param owner the weapon's GUID
   * @param mode the entry
   * @return the row
   */
  @NotNull
  private static ProjectionRow rowOf(
      @NotNull List<ProjectionRow> rows, @NotNull String owner, @NotNull FireMode mode) {
    return rows.stream()
        .filter(row ->
            row.owner().equals(owner)
                && row.modeIndex() == mode.modeIndex()
                && Objects.equals(row.pellets(), mode.pellets())
                && Objects.equals(row.fireRate(), mode.fireRate()))
        .findFirst()
        .orElseThrow(() -> new AssertionError("no projection row for " + owner + " " + mode));
  }

  /**
   * Reads the {@code nominalBullet} rows of the fixture's {@code projections.weaponCombatBases}.
   *
   * @return the rows
   */
  @NotNull
  private static List<ProjectionRow> projectionRows() {
    JsonNode bases =
        JsonMapper.builder()
            .build()
            .readTree(fixture())
            .path("catalog")
            .path("projections")
            .path("weaponCombatBases")
            .path("rows");
    List<ProjectionRow> out = new ArrayList<>();
    for (JsonNode row : bases) {
      JsonNode model = value(row.get("model"));
      if (!"nominalBullet".equals(model.path("type").stringValue(null))) {
        continue;
      }
      JsonNode values = value(model.get("values"));
      JsonNode damage = value(values.get("damage"));
      out.add(
          new ProjectionRow(
              value(row.get("ownerGuid")).stringValue(),
              value(row.get("modeIndex")).intValue(),
              value(values.get("projectilesPerDischarge")).intValue(),
              number(values.get("fireRateRpm")),
              channelSum(damage.get("alpha")),
              channelSum(damage.get("nominalDps"))));
    }
    return out;
  }

  /**
   * Sums the stated damage channels of one projection value.
   *
   * @param channels the channels by name
   * @return the sum
   */
  private static double channelSum(@NotNull JsonNode channels) {
    double sum = 0;
    for (JsonNode channel : value(channels)) {
      sum += number(channel);
    }
    return sum;
  }

  /**
   * Reads a number written plain or typed ({@code {type, finite}}), inside a sourced cell.
   *
   * @param node the cell
   * @return the number
   */
  private static double number(@Nullable JsonNode node) {
    JsonNode value = value(node);
    return value.isObject() ? value.path("finite").doubleValue() : value.doubleValue();
  }

  /**
   * Unwraps a sourced cell ({@code {state, value, containsEncryptedSource}}).
   *
   * @param node the node
   * @return the cell's value, or the node itself when it is no cell
   */
  @NotNull
  private static JsonNode value(@Nullable JsonNode node) {
    Objects.requireNonNull(node);
    return node.isObject() && node.has("state") && node.has("value") ? node.get("value") : node;
  }

  private static byte @NotNull [] fixture() {
    return P4kTestCatalogues.resourceBytes(P4kTestCatalogues.REDUCED_FIXTURE);
  }
}
