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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kMiningLaser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The values of each item's mining laser component (REQ-P4K-105). */
class P4kReducedMiningLasersTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** The laser most rows belong to. */
  private static final String LASER = "11111111-2222-3333-4444-555555555555";

  /** A cell whose source leaves the value out. */
  private static final String ABSENT =
      "{'state':'absent','value':null,'containsEncryptedSource':false}";

  /** A cell whose source explicitly stores no value. */
  private static final String NULL =
      "{'state':'null','value':null,'containsEncryptedSource':false}";

  /** The modifiers p4kx writes into every modifier group, in its order. */
  private static final List<String> MODIFIER_FIELDS =
      List.of(
          "laserInstability",
          "optimalChargeWindowSizeModifier",
          "resistanceModifier",
          "shatterdamageModifier",
          "clusterFactorModifier",
          "optimalChargeWindowRateModifier",
          "catastrophicChargeWindowRateModifier");

  /** The modifiers of the Hofstede-S2 on LIVE, with an absent, a null and a zero modifier. */
  private static final Map<String, String> HOFSTEDE_MODIFIERS =
      Map.of(
          "laserInstability", modifier("10", false),
          "optimalChargeWindowSizeModifier", modifier("60", false),
          "optimalChargeWindowRateModifier", modifier("20", false),
          "resistanceModifier", modifier("-30", false),
          "shatterdamageModifier", NULL,
          "catastrophicChargeWindowRateModifier", modifier("0", false));

  private final P4kReducedMiningLasers lasers = new P4kReducedMiningLasers();

  @Test
  void aLaser_statesItsThrottleMinimumAndModifiers_aPresentZeroIncluded() {
    lasers.accept(
        row(LASER, 1, f32("0.1"), group(HOFSTEDE_MODIFIERS), filter(modifier("40", false))));

    assertThat(lasers.laser(LASER))
        .isEqualTo(
            new P4kMiningLaser(
                0.1,
                10.0,
                60.0,
                20.0,
                -30.0,
                null,
                null,
                0.0,
                40.0,
                P4kValueOrigin.UNENCRYPTED,
                Set.of()));
    assertThat(lasers.laser(LASER).statesValue()).isTrue();
  }

  @Test
  void anEncryptedValueCell_marksTheLaserEncrypted() {
    lasers.accept(
        row(
            LASER,
            1,
            f32("0.1"),
            group(Map.of("catastrophicChargeWindowRateModifier", modifier("0", true))),
            ABSENT));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.catastrophicWindowRate()).isEqualTo(0.0);
    assertThat(laser.origin()).isEqualTo(P4kValueOrigin.ENCRYPTED);
  }

  @Test
  void aModifierOfAnotherKind_isUnreadable_andStatesNoValue() {
    lasers.accept(
        row(
            LASER,
            1,
            f32("0.1"),
            group(
                Map.of(
                    "resistanceModifier",
                    cell(
                        "{'sourceType':"
                            + cell("'FloatModifierAdditive'", false)
                            + ",'value':"
                            + cell("{'type':'f32','finite':-30.0}", false)
                            + "}",
                        false))),
            filter(modifier("40", false))));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.resistance()).isNull();
    assertThat(laser.inertFilter()).isEqualTo(40.0);
    assertThat(laser.unreadable()).containsExactly("miningLaserModifiers.resistanceModifier");
  }

  @Test
  void anUnreadableModifierGroup_isUnreadable_whileTheFilterIsRead() {
    lasers.accept(
        row(
            LASER,
            1,
            f32("0.1"),
            "{'state':'unsupported','value':null,'containsEncryptedSource':false}",
            filter(modifier("40", false))));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.instability()).isNull();
    assertThat(laser.inertFilter()).isEqualTo(40.0);
    assertThat(laser.unreadable()).containsExactly("miningLaserModifiers");
  }

  @Test
  void aModifierTheGroupLacks_isUnreadable_whileTheOthersAreRead() {
    lasers.accept(
        row(
            LASER,
            1,
            f32("0.1"),
            cell("{'resistanceModifier':" + modifier("-30", false) + "}", false),
            ABSENT));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.resistance()).isEqualTo(-30.0);
    assertThat(laser.unreadable())
        .hasSize(MODIFIER_FIELDS.size() - 1)
        .contains("miningLaserModifiers.clusterFactorModifier")
        .doesNotContain("miningLaserModifiers.resistanceModifier");
  }

  @Test
  void aGroupTheRowLacks_isUnreadable() {
    ObjectNode row = (ObjectNode) row(LASER, 1, f32("0.1"), ABSENT, filter(modifier("40", false)));
    row.remove("filterParams");
    lasers.accept(row);

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.inertFilter()).isNull();
    assertThat(laser.throttleMinimum()).isEqualTo(0.1);
    assertThat(laser.unreadable()).containsExactly("filterParams");
  }

  @Test
  void aNullGroup_statesNoValue() {
    lasers.accept(row(LASER, 1, f32("0.1"), NULL, NULL));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.throttleMinimum()).isEqualTo(0.1);
    assertThat(laser.instability()).isNull();
    assertThat(laser.unreadable()).isEmpty();
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'state':'present','value':{'type':'f32','finite':1.5},'containsEncryptedSource':false}",
        "{'state':'present','value':{'type':'f32','finite':-0.1},'containsEncryptedSource':false}",
        "{'state':'present','value':{'type':'f32','finite':null},'containsEncryptedSource':false}",
        "{'state':'unreadable','value':null,'containsEncryptedSource':false}"
      })
  void aThrottleMinimumThatIsNoShare_isUnreadable(@NotNull String throttle) {
    lasers.accept(row(LASER, 1, throttle, ABSENT, ABSENT));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.throttleMinimum()).isNull();
    assertThat(laser.unreadable()).containsExactly("throttleMinimum");
  }

  @Test
  void aLaserWithoutStatedValues_statesNone() {
    lasers.accept(row(LASER, 1, ABSENT, ABSENT, ABSENT));

    P4kMiningLaser laser = lasers.laser(LASER);
    assertThat(laser.statesValue()).isFalse();
    assertThat(laser.unreadable()).isEmpty();
  }

  @Test
  void ofSeveralComponents_theLowestOrdinalStandsForTheItem() {
    lasers.accept(
        row(LASER, 2, ABSENT, group(Map.of("resistanceModifier", modifier("-10", false))), ABSENT));
    lasers.accept(
        row(LASER, 1, ABSENT, group(Map.of("resistanceModifier", modifier("-30", false))), ABSENT));
    lasers.accept(
        row(LASER, 3, ABSENT, group(Map.of("resistanceModifier", modifier("-50", false))), ABSENT));

    assertThat(lasers.laser(LASER).resistance()).isEqualTo(-30.0);
  }

  @Test
  void anItemWithoutALaserRow_hasNoLaser() {
    lasers.accept(row(LASER, 1, f32("0.1"), ABSENT, ABSENT));

    assertThat(lasers.laser("22222222-2222-3333-4444-555555555555")).isNull();
  }

  /**
   * Builds a laser row in the shape of p4kx's {@code configurations.miningLasers}.
   *
   * @param owner the owner GUID
   * @param ordinal the component ordinal
   * @param throttle the throttle minimum's cell
   * @param modifiers the modifier group's cell
   * @param filter the filter's cell
   * @return the row
   */
  @NotNull
  private static JsonNode row(
      @NotNull String owner,
      int ordinal,
      @NotNull String throttle,
      @NotNull String modifiers,
      @NotNull String filter) {
    return json(
        "{'ownerGuid':"
            + cell("'" + owner + "'", false)
            + ",'ownerRecordIndex':"
            + cell("7", false)
            + ",'componentOrdinal':"
            + cell(String.valueOf(ordinal), false)
            + ",'sourceType':"
            + cell("'SEntityComponentMiningLaserParams'", false)
            + ",'throttleLerpSpeed':"
            + f32("7")
            + ",'throttleMinimum':"
            + throttle
            + ",'usesPowerThrottle':"
            + cell("false", false)
            + ",'miningLaserModifiers':"
            + modifiers
            + ",'filterParams':"
            + filter
            + ",'additionalFields':{}}");
  }

  /**
   * Builds a present modifier group in the shape p4kx writes, every modifier present as a field.
   *
   * @param stated the cells of the modifiers that state a value, by field; every other modifier is
   *     absent
   * @return the group's cell
   */
  @NotNull
  private static String group(@NotNull Map<String, String> stated) {
    Map<String, String> fields = new LinkedHashMap<>();
    fields.put("sourceType", cell("'MiningLaserModifiers'", false));
    fields.put("isOptimalRateGood", cell("true", false));
    MODIFIER_FIELDS.forEach(field -> fields.put(field, stated.getOrDefault(field, ABSENT)));
    StringBuilder json = new StringBuilder("{");
    fields.forEach((field, value) ->
        json.append(json.length() > 1 ? "," : "")
            .append('\'')
            .append(field)
            .append("':")
            .append(value));
    return cell(json.append('}').toString(), false);
  }

  /**
   * Wraps a filter modifier in a present filter.
   *
   * @param modifier the filter modifier's cell
   * @return the filter's cell
   */
  @NotNull
  private static String filter(@NotNull String modifier) {
    return cell(
        "{'sourceType':"
            + cell("'MiningFilterParams'", false)
            + ",'filterModifier':"
            + modifier
            + "}",
        false);
  }

  /**
   * Builds a present multiplicative modifier.
   *
   * @param percent the change in percent
   * @param encrypted whether its value cell is marked encrypted
   * @return the modifier's cell
   */
  @NotNull
  private static String modifier(@NotNull String percent, boolean encrypted) {
    return cell(
        "{'sourceType':"
            + cell("'FloatModifierMultiplicative'", false)
            + ",'value':"
            + cell("{'type':'f32','finite':" + percent + "}", encrypted)
            + ",'additionalFields':{}}",
        false);
  }

  /**
   * Builds a present, unencrypted f32 cell.
   *
   * @param number the number
   * @return the cell
   */
  @NotNull
  private static String f32(@NotNull String number) {
    return cell("{'type':'f32','finite':" + number + "}", false);
  }

  /**
   * Wraps a value in a present cell.
   *
   * @param value the value's JSON, with single quotes
   * @param encrypted whether the cell is marked encrypted
   * @return the cell's JSON, with single quotes
   */
  @NotNull
  private static String cell(@NotNull String value, boolean encrypted) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':" + encrypted + "}";
  }

  /**
   * Parses JSON written with single quotes.
   *
   * @param text the JSON with single quotes for double quotes
   * @return the tree
   */
  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }
}
