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

import de.greluc.krt.profit.basetool.backend.catalogue.api.Manufacturer;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipManufacturerWords;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStorePledge;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

/**
 * Which stored ship type a pledge-dataset entry finds (REQ-P4K-087): a stored RSI identity first,
 * then the slug of the UEX store URL, then the short store name; the first step with a hit decides.
 */
class P4kPledgeMatcherTest {

  /** The store URL every slug of these tests sits under. */
  private static final String STORE_URL = "https://robertsspaceindustries.com/pledge/ships/";

  private final Manufacturer esperia = manufacturer();

  @Test
  void theRsiIdOfAStoredIdentity_winsOverTheSlugAndTheName() {
    ShipType held = row("Esperia Talon", null, esperia);
    ShipType other = row("Prowler", STORE_URL + "esperia/Prowler", null);
    P4kPledgeMatcher matcher = matcher(List.of(held, other), List.of(identity(101, held)));

    assertThat(matcher.find(entry(101, "Prowler", "Prowler")))
        .isEqualTo(new P4kPledgeMatcher.One(held, P4kPledgeMatchKey.RSI_ID));
  }

  @Test
  void withoutAnIdentity_theSlugIsTheLastPathSegmentOfTheStoreUrl_ignoringCase() {
    ShipType sold =
        row("Prowler Utility", STORE_URL + "esperia/Prowler-Utility/?ref=pledge#top", null);
    ShipType named = row("Esperia Talon", null, esperia);
    P4kPledgeMatcher matcher = matcher(List.of(sold, named), List.of());

    assertThat(matcher.find(entry(202, " PROWLER-UTILITY ", "Talon")))
        .isEqualTo(new P4kPledgeMatcher.One(sold, P4kPledgeMatchKey.SLUG));
  }

  @Test
  void withoutIdentityAndSlug_theShortStoreNameMatches_withOrWithoutTheManufacturerWord() {
    ShipType talon = row("Esperia Talon", null, esperia);
    ShipType prowler = row("Prowler", null, null);
    P4kPledgeMatcher matcher = matcher(List.of(talon, prowler), List.of());

    assertThat(matcher.find(entry(303, "no-such-slug", "Talon")))
        .isEqualTo(new P4kPledgeMatcher.One(talon, P4kPledgeMatchKey.STORE_NAME));
    assertThat(matcher.find(entry(304, null, "esperia talon")))
        .isEqualTo(new P4kPledgeMatcher.One(talon, P4kPledgeMatchKey.STORE_NAME));
    assertThat(matcher.find(entry(305, null, "Esperia Prowler")))
        .isEqualTo(new P4kPledgeMatcher.One(prowler, P4kPledgeMatchKey.STORE_NAME));
  }

  @Test
  void twoRowsOnOneStep_areSeveral_withThatStepsKey() {
    ShipType first = row("Hull A", STORE_URL + "misc/Hull-A", null);
    ShipType second = row("Hull A Pirate", STORE_URL + "misc/hull-a", null);
    ShipType branded = row("Esperia Glaive", null, esperia);
    ShipType plain = row("Glaive", null, null);
    P4kPledgeMatcher matcher = matcher(List.of(first, second, branded, plain), List.of());

    assertSeveral(matcher.find(entry(401, "Hull-A", null)), P4kPledgeMatchKey.SLUG, first, second);
    assertSeveral(
        matcher.find(entry(402, null, "Glaive")), P4kPledgeMatchKey.STORE_NAME, branded, plain);
  }

  @Test
  void theFirstStepWithAHitDecides_soSeveralSlugRowsOutweighOneNameRow() {
    ShipType first = row("Reclaimer", STORE_URL + "aegis/Reclaimer", null);
    ShipType second = row("Reclaimer Best In Show", STORE_URL + "aegis/reclaimer", null);
    ShipType named = row("Esperia Talon", null, esperia);
    P4kPledgeMatcher matcher = matcher(List.of(first, second, named), List.of());

    assertSeveral(
        matcher.find(entry(501, "Reclaimer", "Talon")), P4kPledgeMatchKey.SLUG, first, second);
  }

  /**
   * Asserts that an entry found several rows under one key.
   *
   * @param found what the entry found
   * @param key the key expected to find them
   * @param rows the rows expected
   */
  private static void assertSeveral(
      @NotNull P4kPledgeMatcher.Found found,
      @NotNull P4kPledgeMatchKey key,
      @NotNull ShipType... rows) {
    assertThat(found)
        .isInstanceOfSatisfying(
            P4kPledgeMatcher.Several.class,
            several -> {
              assertThat(several.key()).isEqualTo(key);
              assertThat(several.rows()).containsExactlyInAnyOrder(rows);
            });
  }

  @Test
  void anEntryNoStepFinds_isNone() {
    ShipType talon = row("Esperia Talon", STORE_URL + "esperia/Talon", esperia);
    P4kPledgeMatcher matcher = matcher(List.of(talon), List.of(identity(601, talon)));

    assertThat(matcher.find(entry(602, "unknown-slug", "Unknown Ship")))
        .isEqualTo(new P4kPledgeMatcher.None());
    assertThat(matcher.find(new P4kShipStorePledge(null, null, null, null, null)))
        .isEqualTo(new P4kPledgeMatcher.None());
  }

  @Test
  void anIdentityOfARowTheMatcherDoesNotHold_isIgnored() {
    ShipType sold = row("Prowler", STORE_URL + "esperia/Prowler", null);
    ShipTypeRsiIdentity orphan = new ShipTypeRsiIdentity();
    orphan.setRsiId(701);
    orphan.setShipTypeId(UUID.randomUUID());
    orphan.setSource(RsiIdentitySource.PLEDGE_DATASET);
    P4kPledgeMatcher matcher = matcher(List.of(sold), List.of(orphan));

    assertThat(matcher.find(entry(701, null, null))).isEqualTo(new P4kPledgeMatcher.None());
    assertThat(matcher.find(entry(701, "Prowler", null)))
        .isEqualTo(new P4kPledgeMatcher.One(sold, P4kPledgeMatchKey.SLUG));
  }

  /**
   * Builds the manufacturer whose name word the short names drop.
   *
   * @return Esperia, unsaved
   */
  @NotNull
  private static Manufacturer manufacturer() {
    Manufacturer manufacturer = new Manufacturer();
    manufacturer.setId(UUID.randomUUID());
    manufacturer.setName("Esperia");
    manufacturer.setAbbreviation("ESPR");
    return manufacturer;
  }

  @NotNull
  private static ShipType row(
      @NotNull String name, @Nullable String urlStore, @Nullable Manufacturer manufacturer) {
    ShipType row = new ShipType();
    row.setId(UUID.randomUUID());
    row.setName(name);
    row.setUrlStore(urlStore);
    row.setManufacturer(manufacturer);
    return row;
  }

  @NotNull
  private static ShipTypeRsiIdentity identity(int rsiId, @NotNull ShipType row) {
    ShipTypeRsiIdentity identity = new ShipTypeRsiIdentity();
    identity.setRsiId(rsiId);
    identity.setShipTypeId(row.getId());
    identity.setSource(RsiIdentitySource.PLEDGE_DATASET);
    return identity;
  }

  @NotNull
  private static P4kShipStorePledge entry(
      int rsiId, @Nullable String slug, @Nullable String storeName) {
    return new P4kShipStorePledge(rsiId, slug, storeName, "ESPR", "in-concept");
  }

  @NotNull
  private static P4kPledgeMatcher matcher(
      @NotNull List<ShipType> rows, @NotNull List<ShipTypeRsiIdentity> identities) {
    return P4kPledgeMatcher.of(rows, identities, ShipType::getName, ShipManufacturerWords.of(rows));
  }
}
