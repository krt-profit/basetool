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

package de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb;

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.blueprint;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.item;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.line;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.manufacturer;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.modifier;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.property;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.range;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.select;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.scmdb.ScmdbP4kRecords.tier;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.correction.P4kCorrectionValues;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kBlueprintDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kItemDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kKind;
import jakarta.validation.Validation;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Maps scmdb's entries onto addresses of the parsed export, whole or not at all, and leaves out
 * every value the export already carries (REQ-P4K-098).
 */
class ScmdbMapperTest {

  private static final String SYNTHETIC_DYNAMICS = "0b1c2d3e-4f5a-4b6c-8d7e-9f0a1b2c3d4e";
  private static final String OTHER_WORKS = "1c2d3e4f-5a6b-4c7d-9e8f-0a1b2c3d4e5f";
  private static final String TWIN_FORGE_A = "2d3e4f5a-6b7c-4d8e-8f9a-1b2c3d4e5f6a";
  private static final String TWIN_FORGE_B = "3e4f5a6b-7c8d-4e9f-9a0b-2c3d4e5f6a7b";
  private static final String COOLER = "4f5a6b7c-8d9e-4f0a-8b1c-3d4e5f6a7b8c";
  private static final String OTHER_ITEM = "5a6b7c8d-9e0f-4a1b-9c2d-4e5f6a7b8c9d";
  private static final String PANEL_BLUEPRINT = "6b7c8d9e-0f1a-4b2c-8d3e-5f6a7b8c9d0e";
  private static final String CROWDED_BLUEPRINT = "7c8d9e0f-1a2b-4c3d-9e4f-6a7b8c9d0e1f";
  private static final String WIDE_BLUEPRINT = "8d9e0f1a-2b3c-4d4e-8f5a-7b8c9d0e1f2a";
  private static final String MITIGATION = "9e0f1a2b-3c4d-4e5f-9a6b-8c9d0e1f2a3b";
  private static final String HARDNESS = "af1a2b3c-4d5e-4f6a-8b7c-9d0e1f2a3b4c";
  private static final String LENDER = "b0a1b2c3-d4e5-4f60-8a1b-2c3d4e5f6a7b";
  private static final String LENDER_SIBLING = "c1b2c3d4-e5f6-4a71-9b2c-3d4e5f6a7b8c";
  private static final String BORROWER = "d2c3d4e5-f6a7-4b82-8c3d-4e5f6a7b8c9d";
  private static final String PAINT_LOGO = "e3d4e5f6-a7b8-4c93-9d4e-5f6a7b8c9d0e";
  private static final String BORROWED_ITEM = "f4e5f6a7-b8c9-4da4-8e5f-6a7b8c9d0e1f";
  private static final String SIBLING_ITEM = "05f6a7b8-c9d0-4eb5-9f6a-7b8c9d0e1f2a";
  private static final String ORPHAN_BLUEPRINT = "16a7b8c9-d0e1-4fc6-8a7b-8c9d0e1f2a3b";
  private static final String ITEMLESS_BLUEPRINT = "27b8c9d0-e1f2-4ad7-9b8c-9d0e1f2a3b4c";
  private static final String LENDER_KEY = "@manufacturer_NameLNDR";
  private static final String LENDER_NAME = "Lender Arms";
  private static final String MANUFACTURER_RECORDS = "libs/foundry/records/scitemmanufacturer/";
  private static final String MODIFIER_PATH =
      "tiers[0].mandatory.options[slot=SEGMENT PANELING].modifiers[propertyGuid="
          + MITIGATION
          + "].ranges[0].";

  /** The Basetool's name of the borrower's row, which the export spells nowhere. */
  private static final Map<UUID, String> ROW_NAMES =
      Map.of(UUID.fromString(BORROWER), "Borrower Ox");

  private static final P4kItemDto COOLER_ITEM = item(COOLER, "Cooler", SYNTHETIC_DYNAMICS);

  private static final P4kBlueprintDto PANEL =
      blueprint(
          PANEL_BLUEPRINT,
          "Plain Name",
          COOLER,
          List.of(
              tier(
                  select(
                      null,
                      line("FRAME", modifier(MITIGATION, range(0.8, 0.9))),
                      line(
                          "SEGMENT PANELING",
                          modifier(MITIGATION, range(0.85, 0.95)),
                          modifier(HARDNESS, range(1.0, 1.2)))),
                  null)));

  private static final P4kCatalogue CATALOGUE =
      ScmdbP4kRecords.catalogue(
          List.of(
              manufacturer(SYNTHETIC_DYNAMICS, "Synthetic Dynamics", "SYND"),
              manufacturer(OTHER_WORKS, "Other Works", "OTWK"),
              manufacturer(TWIN_FORGE_A, "Twin Forge", "TWFA"),
              manufacturer(TWIN_FORGE_B, "Twin Forge", "TWFB"),
              manufacturer(
                  LENDER, "LNDR", "LNDR", LENDER_KEY, LENDER_NAME, MANUFACTURER_RECORDS + "lndr"),
              manufacturer(
                  LENDER_SIBLING,
                  "LNDR_2025",
                  "LNDR",
                  LENDER_KEY,
                  LENDER_NAME,
                  MANUFACTURER_RECORDS + "lndr_2025"),
              manufacturer(
                  BORROWER, "BRWR", "BRWR", LENDER_KEY, LENDER_NAME, MANUFACTURER_RECORDS + "brwr"),
              manufacturer(
                  PAINT_LOGO,
                  "LNDR_Paint",
                  "LNDP",
                  LENDER_KEY,
                  LENDER_NAME,
                  MANUFACTURER_RECORDS + "paintcolorlogos/lndr_paint")),
          List.of(
              COOLER_ITEM,
              item(BORROWED_ITEM, "WeaponGun", BORROWER),
              item(SIBLING_ITEM, "WeaponGun", LENDER_SIBLING)),
          List.of(
              PANEL,
              blueprint(ORPHAN_BLUEPRINT, "Orphan", OTHER_ITEM, null),
              blueprint(ITEMLESS_BLUEPRINT, "Itemless", "no-guid", null),
              blueprint(
                  CROWDED_BLUEPRINT,
                  "Crowded",
                  COOLER,
                  List.of(
                      tier(
                          select(
                              null,
                              line("SEGMENT PANELING", modifier(MITIGATION, range(0.8, 0.9))),
                              line("Segment Paneling", modifier(MITIGATION, range(0.8, 0.9)))),
                          null))),
              blueprint(
                  WIDE_BLUEPRINT,
                  "Wide",
                  COOLER,
                  List.of(
                      tier(
                          select(
                              null,
                              line(
                                  "SEGMENT PANELING",
                                  modifier(MITIGATION, range(0.8, 0.9), range(0.9, 1.0)))),
                          null)))),
          List.of(
              property(MITIGATION, "GPP_Armor_DamageMitigation"),
              property(HARDNESS, "GPP_Armor_Hardness")));

  private static final JsonMapper JSON = JsonMapper.builder().build();

  private final ScmdbMapper mapper =
      new ScmdbMapper(
          new P4kCorrectionValues(JSON, Validation.buildDefaultValidatorFactory().getValidator()));

  @Test
  void anAttachType_mapsOntoTheItemsType_asCanonicalJson() {
    ScmdbEntry entry =
        entity(COOLER, "{\"attachType\": \"FuelNozzle\", \"cgItemType\": \"FuelNozzle\"}");

    ScmdbMapping mapping = map(entry);

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .singleElement()
        .satisfies(target -> {
          assertThat(target.entry()).isSameAs(entry);
          assertThat(target.kind()).isEqualTo(P4kKind.ITEM);
          assertThat(target.record()).isSameAs(COOLER_ITEM);
          assertThat(target.recordGuid()).isEqualTo(UUID.fromString(COOLER));
          assertThat(target.path().text()).isEqualTo("type");
          assertThat(target.value()).isEqualTo("\"FuelNozzle\"");
        });
  }

  @Test
  void aCgItemTypeAlone_leavesTheEntryUnmapped() {
    ScmdbEntry entry = entity(COOLER, "{\"cgItemType\": \"FuelNozzle\"}");

    ScmdbMapping mapping = map(entry);

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped())
        .singleElement()
        .satisfies(unmapped -> {
          assertThat(unmapped.entry()).isSameAs(entry);
          assertThat(unmapped.kind()).isEqualTo(P4kKind.ITEM);
          assertThat(unmapped.record()).isSameAs(COOLER_ITEM);
        });
  }

  @Test
  void aManufacturer_matchesAnEnglishNameOrCode_withoutCase() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"manufacturer\": \"other WORKS\"}"),
            entity(COOLER, "{\"manufacturer\": \"otwk\"}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(ScmdbMapperTest::pathOf, ScmdbMapping.Target::value)
        .containsExactly(
            tuple("manufacturerGuid", "\"" + OTHER_WORKS + "\""),
            tuple("manufacturerGuid", "\"" + OTHER_WORKS + "\""));
  }

  @Test
  void anAmbiguousOrUnknownManufacturer_leavesTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"manufacturer\": \"Twin Forge\"}"),
            entity(COOLER, "{\"manufacturer\": \"Nobody Industries\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).hasSize(2);
  }

  @Test
  void aRowsName_namesTheRecordItsRowHolds_soAnItemOfThatRecordNeedsNoCorrection() {
    ScmdbMapping mapping = map(entity(BORROWED_ITEM, "{\"manufacturer\": \"borrower OX\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void aRowsNameOrABorrowersCode_movesAnItemOfAnotherBrandToTheBorrower() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"manufacturer\": \"Borrower Ox\"}"),
            entity(COOLER, "{\"manufacturer\": \"brwr\"}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(ScmdbMapperTest::pathOf, ScmdbMapping.Target::value)
        .containsExactly(
            tuple("manufacturerGuid", "\"" + BORROWER + "\""),
            tuple("manufacturerGuid", "\"" + BORROWER + "\""));
  }

  @Test
  void aBorrowedName_namesOnlyItsBrand_andAPaintLogoOrShopRecordNamesNothing() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"manufacturer\": \"" + LENDER_NAME + "\"}"),
            entity(COOLER, "{\"manufacturer\": \"LNDP\"}"));

    assertThat(mapping.targets())
        .extracting(ScmdbMapperTest::pathOf, ScmdbMapping.Target::value)
        .containsExactly(tuple("manufacturerGuid", "\"" + LENDER + "\""));
    assertThat(mapping.unmapped())
        .singleElement()
        .satisfies(unmapped -> assertThat(unmapped.entry().expected().toString()).contains("LNDP"));
  }

  @Test
  void aSiblingsCodeNamesItsBrandsPrimary_andAnItemOfTheSiblingKeepsItsManufacturer() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"manufacturer\": \"lndr\"}"),
            entity(SIBLING_ITEM, "{\"manufacturer\": \"" + LENDER_NAME + "\"}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(ScmdbMapping.Target::recordGuid, ScmdbMapping.Target::value)
        .containsExactly(tuple(UUID.fromString(COOLER), "\"" + LENDER + "\""));
  }

  @Test
  void anUnknownKeyANonStringValueOrNoValue_leavesTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"subType\": \"Small\"}"),
            entity(COOLER, "{\"attachType\": 7}"),
            entity(COOLER, "{\"attachType\": null}"),
            entity(COOLER, "{}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).hasSize(4);
  }

  @Test
  void aBlankAttachTypeManufacturerOrLabel_leavesTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, "{\"attachType\": \"  \"}"),
            entity(COOLER, "{\"manufacturer\": \"\"}"),
            blueprintEntry(PANEL_BLUEPRINT, ScmdbMapper.LABEL, "{\"name\": \" \"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).hasSize(3);
  }

  @Test
  void valuesTheExportAlreadyCarries_yieldNoTarget_andNoUnmappedEntry() {
    ScmdbMapping mapping =
        map(entity(COOLER, "{\"attachType\": \"Cooler\", \"manufacturer\": \"synd\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void onlyTheValuesThatDiffer_becomeTargets() {
    ScmdbMapping mapping =
        map(entity(COOLER, "{\"attachType\": \"Cooler\", \"manufacturer\": \"Other Works\"}"));

    assertThat(mapping.targets())
        .extracting(ScmdbMapperTest::pathOf, ScmdbMapping.Target::value)
        .containsExactly(tuple("manufacturerGuid", "\"" + OTHER_WORKS + "\""));
  }

  @Test
  void anEntryWithOneValueItCannotMap_yieldsNoTargetAtAll() {
    ScmdbMapping mapping =
        map(
            entity(
                COOLER,
                "{\"attachType\": \"FuelNozzle\", \"manufacturer\": \"Nobody Industries\"}"),
            modifierEntry(
                "Segment Paneling",
                "armor_damagemitigation",
                "{\"modifierAtStart\": 0.9, \"modifierAtEnd\": \"high\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped())
        .extracting(ScmdbMapping.Unmapped::kind)
        .containsExactly(P4kKind.ITEM, P4kKind.BLUEPRINT);
  }

  @Test
  void anEntryAboutARecordTheExportDoesNotListAsItsKind_yieldsNothing() {
    ScmdbMapping mapping =
        map(
            entity(OTHER_ITEM, "{\"attachType\": \"FuelNozzle\"}"),
            entity(PANEL_BLUEPRINT, "{\"attachType\": \"FuelNozzle\"}"),
            blueprintEntry(COOLER, ScmdbMapper.LABEL, "{\"name\": \"Synthetic Marker\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void anEntryWithoutExpectedValuesOrWithoutAGuid_yieldsNothing() {
    ScmdbMapping mapping =
        map(
            entity(COOLER, null),
            new ScmdbEntry(
                ScmdbSection.ENTITY,
                null,
                null,
                null,
                null,
                JSON.readTree("{\"attachType\": \"FuelNozzle\"}"),
                null));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void aLabelEntry_mapsOntoTheEnglishNameOfTheBlueprintsProducedItem() {
    ScmdbMapping mapping =
        map(blueprintEntry(PANEL_BLUEPRINT, ScmdbMapper.LABEL, "{\"name\": \"Synthetic Marker\"}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(
            ScmdbMapping.Target::kind,
            ScmdbMapping.Target::record,
            ScmdbMapping.Target::recordGuid,
            ScmdbMapperTest::pathOf,
            ScmdbMapping.Target::value)
        .containsExactly(
            tuple(
                P4kKind.ITEM,
                COOLER_ITEM,
                UUID.fromString(COOLER),
                "name.en",
                "\"Synthetic Marker\""));
  }

  @Test
  void aLabelEntryNamingTheProducedItemsName_yieldsNoTarget() {
    ScmdbMapping mapping =
        map(blueprintEntry(PANEL_BLUEPRINT, ScmdbMapper.LABEL, "{\"name\": \"Synthetic Item\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void aLabelEntryWhoseProducedItemTheExportDoesNotList_rests() {
    ScmdbMapping mapping =
        map(
            blueprintEntry(
                ORPHAN_BLUEPRINT, ScmdbMapper.LABEL, "{\"name\": \"Synthetic Marker\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void aLabelEntryOfABlueprintWithoutAProducedItem_leavesTheBlueprintsEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            blueprintEntry(
                ITEMLESS_BLUEPRINT, ScmdbMapper.LABEL, "{\"name\": \"Synthetic Marker\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped())
        .singleElement()
        .satisfies(unmapped -> {
          assertThat(unmapped.kind()).isEqualTo(P4kKind.BLUEPRINT);
          assertThat(unmapped.record().guid()).isEqualTo(ITEMLESS_BLUEPRINT);
        });
  }

  @Test
  void aLabelEntryNamingMoreThanTheName_leavesTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            blueprintEntry(
                PANEL_BLUEPRINT,
                ScmdbMapper.LABEL,
                "{\"name\": \"Synthetic Marker\", \"colour\": \"red\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).hasSize(1);
  }

  @Test
  void anEntityEntry_mapsOntoTheProducedItemInLowerCase_andIgnoresItsName() {
    ScmdbMapping mapping =
        map(
            blueprintEntry(
                PANEL_BLUEPRINT,
                ScmdbMapper.ENTITY,
                "{\"entityClass\": \""
                    + OTHER_ITEM.toUpperCase(Locale.ROOT)
                    + "\", \"name\": \"Some Display Name\"}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(ScmdbMapperTest::pathOf, ScmdbMapping.Target::value)
        .containsExactly(tuple("producedItemGuid", "\"" + OTHER_ITEM + "\""));
  }

  @Test
  void anEntityEntryNamingTheProducedItemInUpperCase_yieldsNoTarget() {
    ScmdbMapping mapping =
        map(
            blueprintEntry(
                PANEL_BLUEPRINT,
                ScmdbMapper.ENTITY,
                "{\"entityClass\": \"" + COOLER.toUpperCase(Locale.ROOT) + "\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void anEntityEntryWithoutAGuidOrWithAnotherValue_leavesTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            blueprintEntry(PANEL_BLUEPRINT, ScmdbMapper.ENTITY, "{\"entityClass\": \"no-guid\"}"),
            blueprintEntry(PANEL_BLUEPRINT, ScmdbMapper.ENTITY, "{\"entityClass\": \"1-2-3-4-5\"}"),
            blueprintEntry(
                PANEL_BLUEPRINT,
                ScmdbMapper.ENTITY,
                "{\"entityClass\": \"" + OTHER_ITEM + "\", \"size\": \"2\"}"),
            blueprintEntry(PANEL_BLUEPRINT, ScmdbMapper.ENTITY, "{\"name\": \"Only A Name\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).hasSize(4);
  }

  @Test
  void aModifierEntry_namesTheStartAndEndOfTheOneModifierOfThePropertyInTheSlot() {
    ScmdbMapping mapping =
        map(
            modifierEntry(
                "Segment Paneling",
                "armor_damagemitigation",
                "{\"modifierAtStart\": 0.9, \"modifierAtEnd\": 1.05}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(ScmdbMapping.Target::kind, ScmdbMapperTest::pathOf, ScmdbMapping.Target::value)
        .containsExactly(
            tuple(P4kKind.BLUEPRINT, MODIFIER_PATH + "atStart", "0.9"),
            tuple(P4kKind.BLUEPRINT, MODIFIER_PATH + "atEnd", "1.05"));
  }

  @Test
  void theSlotAndThePropertysClassName_matchWithoutCase_withOrWithoutThePrefix() {
    ScmdbMapping mapping =
        map(
            modifierEntry(
                "segment PANELING", "ARMOR_DAMAGEMITIGATION", "{\"modifierAtStart\": 0.9}"),
            modifierEntry(
                "SEGMENT PANELING", "gpp_armor_damagemitigation", "{\"modifierAtStart\": 0.9}"));

    assertThat(mapping.unmapped()).isEmpty();
    assertThat(mapping.targets())
        .extracting(ScmdbMapperTest::pathOf)
        .containsExactly(MODIFIER_PATH + "atStart", MODIFIER_PATH + "atStart");
  }

  @Test
  void aModifierValueTheExportCarries_yieldsNoTarget() {
    ScmdbMapping mapping =
        map(
            modifierEntry(
                "Segment Paneling",
                "armor_damagemitigation",
                "{\"modifierAtStart\": 0.85, \"modifierAtEnd\": 0.95}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).isEmpty();
  }

  @Test
  void twoMatchingModifiers_orAModifierOfTwoRanges_leaveTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            new ScmdbEntry(
                ScmdbSection.BLUEPRINT_RECORD,
                UUID.fromString(CROWDED_BLUEPRINT),
                null,
                "Segment Paneling",
                "armor_damagemitigation",
                JSON.readTree("{\"modifierAtStart\": 0.7}"),
                null),
            new ScmdbEntry(
                ScmdbSection.BLUEPRINT_RECORD,
                UUID.fromString(WIDE_BLUEPRINT),
                null,
                "Segment Paneling",
                "armor_damagemitigation",
                JSON.readTree("{\"modifierAtStart\": 0.7}"),
                null));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped())
        .extracting(unmapped -> unmapped.record().guid())
        .containsExactly(CROWDED_BLUEPRINT, WIDE_BLUEPRINT);
  }

  @Test
  void aModifierEntryReachingNoModifierOrNamingAnotherValue_leavesTheEntryUnmapped() {
    ScmdbMapping mapping =
        map(
            modifierEntry("Nowhere", "armor_damagemitigation", "{\"modifierAtStart\": 0.9}"),
            modifierEntry("Segment Paneling", "unknown_stat", "{\"modifierAtStart\": 0.9}"),
            modifierEntry("Frame", "armor_hardness", "{\"modifierAtStart\": 0.9}"),
            modifierEntry(
                "Segment Paneling", "armor_damagemitigation", "{\"modifierAtMiddle\": 0.9}"),
            modifierEntry(
                "Segment Paneling", "armor_damagemitigation", "{\"modifierAtStart\": \"0.9\"}"),
            modifierEntry(null, "armor_damagemitigation", "{\"modifierAtStart\": 0.9}"),
            blueprintEntry(PANEL_BLUEPRINT, "paint", "{\"name\": \"Synthetic Marker\"}"));

    assertThat(mapping.targets()).isEmpty();
    assertThat(mapping.unmapped()).hasSize(7);
  }

  /**
   * Maps entries onto the fixture's export.
   *
   * @param entries the entries
   * @return the mapping
   */
  private ScmdbMapping map(ScmdbEntry... entries) {
    return mapper.map(new ScmdbIssues(List.of(entries), Map.of()), CATALOGUE, ROW_NAMES);
  }

  /**
   * Builds an entity entry.
   *
   * @param guid the entity-class GUID
   * @param expected the expected values as a JSON object, or {@code null}
   * @return the entry
   */
  private static ScmdbEntry entity(@NotNull String guid, @Nullable String expected) {
    return new ScmdbEntry(
        ScmdbSection.ENTITY,
        UUID.fromString(guid),
        null,
        null,
        null,
        expected == null ? null : JSON.readTree(expected),
        "Synthetic note.");
  }

  /**
   * Builds a blueprint entry of a kind.
   *
   * @param guid the blueprint GUID
   * @param kind the entry's kind
   * @param expected the expected values as a JSON object
   * @return the entry
   */
  private static ScmdbEntry blueprintEntry(
      @NotNull String guid, @NotNull String kind, @NotNull String expected) {
    return new ScmdbEntry(
        ScmdbSection.BLUEPRINT_RECORD,
        UUID.fromString(guid),
        kind,
        null,
        null,
        JSON.readTree(expected),
        "Synthetic note.");
  }

  /**
   * Builds a modifier entry about the panel blueprint.
   *
   * @param slot the slot, or {@code null}
   * @param propertyKey the property key
   * @param expected the expected values as a JSON object
   * @return the entry
   */
  private static ScmdbEntry modifierEntry(
      @Nullable String slot, @NotNull String propertyKey, @NotNull String expected) {
    return new ScmdbEntry(
        ScmdbSection.BLUEPRINT_RECORD,
        UUID.fromString(PANEL_BLUEPRINT),
        null,
        slot,
        propertyKey,
        JSON.readTree(expected),
        "Synthetic note.");
  }

  /**
   * Reads a target's path text.
   *
   * @param target the target
   * @return the path text
   */
  private static String pathOf(ScmdbMapping.Target target) {
    return target.path().text();
  }
}
