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

import de.greluc.krt.profit.basetool.backend.catalogue.api.GameItemSourceSystem;
import de.greluc.krt.profit.basetool.backend.catalogue.api.ShipType;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLocalisedText;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kShipStoreSlug;
import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * The ship match's RSI step (REQ-P4K-085): a record whose GUID an active {@code shipStoreSlugs}
 * binding ties to an RSI identity matches the row holding that identity, after the GUID and Wiki
 * steps and before the class-name and name steps.
 */
class P4kRowMatcherRsiStepTest {

  private static final UUID GUID = UUID.fromString("7a1e0c55-4d1b-4c3e-9a5f-000000005150");

  private static final int RSI_ID = 5_150;

  private static final String SLUG = "rsi-step-probe";

  private static final String CLASS_NAME = "RSI_STEP_Probe";

  private static final String NAME = "Rsi Step Probe";

  private static final P4kCatalogue CATALOGUE =
      new P4kCatalogueReader(JsonMapper.builder().build())
          .read(new ByteArrayInputStream(P4kTestCatalogues.fixtureBytes()), Long.MAX_VALUE);

  private final P4kShipDto record = ship();

  private ShipType pledged;

  @BeforeEach
  void setUp() {
    pledged = row("Pledged probe", null);
  }

  @Test
  void aRecordABindingTiesToAnRsiIdentityMatchesTheRowHoldingIt() {
    assertThat(match(matcher(List.of(pledged), true), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(pledged, GUID));
  }

  @Test
  void theRsiStepComesBeforeTheClassNameStep() {
    ShipType byClass = row("Class probe", null);
    byClass.setClassName(CLASS_NAME);
    List<ShipType> stored = List.of(pledged, byClass);

    assertThat(match(matcher(stored, false), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(byClass, GUID));
    assertThat(match(matcher(stored, true), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(pledged, GUID));
  }

  @Test
  void theRsiStepComesBeforeTheNameStep() {
    ShipType byName = row(NAME, null);
    List<ShipType> stored = List.of(pledged, byName);

    assertThat(match(matcher(stored, false), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(byName, GUID));
    assertThat(match(matcher(stored, true), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(pledged, GUID));
  }

  @Test
  void theRowHoldingTheGuidComesBeforeTheRsiStep() {
    ShipType holder = row("Holder probe", GUID);

    assertThat(match(matcher(List.of(pledged, holder), true), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(holder, GUID));
  }

  @Test
  void theWikiStepComesBeforeTheRsiStep() {
    ShipType wiki = row("Wiki probe", null);
    wiki.setExternalUuid(GUID);

    assertThat(match(matcher(List.of(pledged, wiki), true), true))
        .isEqualTo(new P4kRowMatcher.Matched<>(wiki, GUID));
  }

  @Test
  void aRowThePledgeDatasetCreatedTakesTheGuidEvenWhereTheSeedingWouldNotCreateTheRecord() {
    pledged.setSourceSystems(GameItemSourceSystem.P4K);
    pledged.setRsiPledgeCreated(true);

    assertThat(match(matcher(List.of(pledged), true), false))
        .isEqualTo(new P4kRowMatcher.Matched<>(pledged, GUID));
  }

  @Test
  void aSeededRowTheRsiStepFindsIsHeldWhereTheSeedingWouldNotCreateTheRecord() {
    pledged.setSourceSystems(GameItemSourceSystem.P4K);

    assertThat(match(matcher(List.of(pledged), true), false))
        .isInstanceOf(P4kRowMatcher.Held.class);
  }

  /**
   * Matches the test's record in a fresh preview.
   *
   * @param matcher the matcher
   * @param creatable whether the seeding rule would create the record
   * @return the match
   */
  private @NotNull P4kRowMatcher.Match<ShipType> match(
      @NotNull P4kRowMatcher<ShipType> matcher, boolean creatable) {
    P4kImportContext context = P4kImportContext.forPreview(CATALOGUE, Instant.now(), Set.of());
    return matcher.match(record, CLASS_NAME, NAME, creatable, context);
  }

  /**
   * Builds the ship matcher over stored rows, with the pledged row holding the test's RSI identity.
   *
   * @param stored the stored ship types
   * @param bound whether an active binding ties the identity's RSI id to the record's GUID
   * @return the matcher
   */
  private @NotNull P4kRowMatcher<ShipType> matcher(@NotNull List<ShipType> stored, boolean bound) {
    P4kShipRsiBinding binding =
        P4kShipRsiBinding.of(
            bound
                ? List.of(
                    new P4kShipStoreSlug(RSI_ID, SLUG, NAME, CLASS_NAME, GUID.toString(), false))
                : List.of(),
            List.of(ShipTypeRsiIdentityFixtures.identity(pledged.getId(), RSI_ID, SLUG, NAME)),
            stored);
    return new P4kRowMatcher<>(
        P4kKind.SHIP,
        guid -> stored.stream().filter(row -> guid.equals(row.getP4kUuid())).findFirst(),
        wiki -> stored.stream().filter(row -> wiki.equals(row.getExternalUuid())).findFirst(),
        ShipType::getExternalUuid,
        "external_uuid",
        className ->
            stored.stream().filter(row -> className.equalsIgnoreCase(row.getClassName())).toList(),
        name -> stored.stream().filter(row -> name.equalsIgnoreCase(row.getName())).toList(),
        ShipType::isP4kSeeded,
        P4kShipCoverage.of(List.of(record), ShipType::getP4kUuid, ShipType::getName, binding));
  }

  /**
   * Builds a stored ship type.
   *
   * @param name its name
   * @param guid its P4K GUID, or {@code null}
   * @return the ship type, with an id of its own
   */
  private static @NotNull ShipType row(@NotNull String name, @Nullable UUID guid) {
    ShipType row = new ShipType();
    row.setId(UUID.randomUUID());
    row.setName(name);
    row.setP4kUuid(guid);
    return row;
  }

  /**
   * Builds the test's player ship record.
   *
   * @return the record
   */
  private static @NotNull P4kShipDto ship() {
    return new P4kShipDto(
        GUID.toString(),
        CLASS_NAME,
        null,
        new P4kLocalisedText(null, NAME, null),
        null,
        null,
        "player",
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null,
        null);
  }
}
