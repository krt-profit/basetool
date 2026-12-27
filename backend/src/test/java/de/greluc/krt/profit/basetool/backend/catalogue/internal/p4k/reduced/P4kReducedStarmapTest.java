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

import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.ABSENT;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.UNREADABLE;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.cell;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.encrypted;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.number;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.object;
import static de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCells.text;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapObjectDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapProfile;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStarmapTravel;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** A starmap object states its facts with the origin of the cells they come from. */
class P4kReducedStarmapTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();
  private static final String OBJECT = "00000000-0000-4000-8000-000000004182";

  /** The amenity named "Clinic". */
  private static final String CLINIC = "aaaaaaaa-1111-4111-8111-111111111111";

  /** The amenity named "Garage". */
  private static final String GARAGE = "bbbbbbbb-1111-4111-8111-111111111111";

  /** An amenity the catalogue does not list. */
  private static final String UNLISTED = "cccccccc-1111-4111-8111-111111111111";

  /** A faction. */
  private static final String FACTION = "ffffffff-1111-4111-8111-111111111111";

  /** A jurisdiction. */
  private static final String LAW = "eeeeeeee-1111-4111-8111-111111111111";

  private static final String TYPE = "00000000-0000-4000-8000-000000004183";

  private final P4kReducedTexts texts = new P4kReducedTexts();
  private final P4kReducedStarmap starmap = new P4kReducedStarmap();
  private final P4kReducedStarmapAmenities amenities = new P4kReducedStarmapAmenities();
  private final P4kReducedJurisdictions jurisdictions = new P4kReducedJurisdictions();

  @Test
  void anObject_statesItsRadii_anExplicitZeroIncluded_andTheRulesOfItsType() {
    acceptType("true", cell("false"));
    acceptObject(
        "quantumTravelData",
        cell(
            object(
                "obstructionRadius",
                number(1009000),
                "arrivalRadius",
                number(1050000),
                "adoptionRadius",
                number(0))),
        "blockTravel",
        cell("true"));

    assertThat(build().travel())
        .isEqualTo(
            new P4kStarmapTravel(
                stated(1009000.0),
                stated(1050000.0),
                stated(0.0),
                stated(true),
                stated(false),
                stated(true)));
  }

  @Test
  void anAbsentOrNonFiniteRadius_andAnObjectWithoutTravelData_stateNone() {
    acceptObject(
        "quantumTravelData",
        cell(
            object(
                "obstructionRadius",
                ABSENT,
                "arrivalRadius",
                cell("{\"type\":\"f32\",\"finite\":null}"),
                "adoptionRadius",
                number(5))));
    acceptObject("quantumTravelData", ABSENT);

    P4kStarmapTravel travel = build().travel();
    assertThat(travel.obstructionRadius()).isEqualTo(P4kSourced.absent());
    assertThat(travel.arrivalRadius()).isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
    assertThat(travel.adoptionRadius()).isEqualTo(stated(5.0));
    assertThat(travel.destination()).isEqualTo(P4kSourced.missing(P4kGap.UNKNOWN));
    assertThat(objects().getLast().travel())
        .isEqualTo(
            new P4kStarmapTravel(
                P4kSourced.absent(),
                P4kSourced.absent(),
                P4kSourced.absent(),
                P4kSourced.missing(P4kGap.UNKNOWN),
                P4kSourced.missing(P4kGap.UNKNOWN),
                P4kSourced.missing(P4kGap.UNKNOWN)));
  }

  @Test
  void anEncryptedRule_makesOnlyItsOwnFactEncrypted() {
    acceptType("true", encrypted("true"));
    acceptObject("blockTravel", cell("false"));

    P4kStarmapTravel travel = build().travel();
    assertThat(travel.destination().origin()).isEqualTo(P4kValueOrigin.UNENCRYPTED);
    assertThat(travel.ignoredAsObstacle())
        .isEqualTo(new P4kSourced<>(true, P4kValueOrigin.ENCRYPTED));
  }

  @Test
  void theAmenities_keepTheOrderAndRepeatsOfTheLinks_andNoLinksAreAnEmptyList() {
    acceptAmenity(CLINIC, text("Clinic"));
    acceptAmenity(GARAGE, encrypted("\"Garage\""));
    acceptObject("amenities", cell("[" + link(CLINIC, "x/y") + "," + link(CLINIC, "x/y") + "]"));
    acceptObject("amenities", cell("[" + link(GARAGE, "x/y") + "," + link(CLINIC, "x/y") + "]"));
    acceptObject("amenities", cell("[]"));

    assertThat(objects())
        .extracting(object -> object.profile().amenities())
        .containsExactly(
            stated(List.of("Clinic", "Clinic")),
            new P4kSourced<>(List.of("Garage", "Clinic"), P4kValueOrigin.ENCRYPTED),
            stated(List.of()));
  }

  @Test
  void anAmenityWithoutAName_leavesTheWholeListUnknown_andAnAbsentListIsNone() {
    acceptAmenity(CLINIC, text("Clinic"));
    acceptAmenity(GARAGE, ABSENT);
    acceptObject("amenities", cell("[" + link(CLINIC, "x/y") + "," + link(GARAGE, "x/y") + "]"));
    acceptObject("amenities", cell("[" + link(UNLISTED, "x/y") + "]"));
    acceptObject("amenities", ABSENT);

    assertThat(objects())
        .extracting(object -> object.profile().amenities())
        .containsExactly(
            P4kSourced.missing(P4kGap.UNKNOWN),
            P4kSourced.missing(P4kGap.UNKNOWN),
            P4kSourced.absent());
  }

  @Test
  void theNavigationIcon_isReadWithItsOrigin_andAnAbsentOneIsNone() {
    acceptObject("navIcon", text("LandingZone"));
    acceptObject("navIcon", encrypted("\"Station\""));
    acceptObject("navIcon", ABSENT);
    acceptObject("navIcon", UNREADABLE);
    acceptObject();

    assertThat(objects())
        .extracting(object -> object.profile().navIcon())
        .containsExactly(
            stated("LandingZone"),
            new P4kSourced<>("Station", P4kValueOrigin.ENCRYPTED),
            P4kSourced.absent(),
            P4kSourced.missing(P4kGap.UNREADABLE),
            P4kSourced.missing(P4kGap.UNKNOWN));
  }

  @Test
  void theFactionAndTheJurisdiction_areTheNamesOfTheirRecords() {
    acceptObject(
        "affiliation",
        link(FACTION, "libs/records/factions_legacy/headhunters"),
        "jurisdiction",
        ABSENT);

    P4kStarmapProfile profile = build().profile();
    assertThat(profile.affiliation()).isEqualTo(stated("headhunters"));
    assertThat(profile.jurisdiction()).isEqualTo(P4kSourced.absent());
  }

  @Test
  void theNameOfAJurisdiction_comesFromItsRow_inBothLanguages() {
    acceptText(
        "law",
        cell(
            object(
                "en",
                cell(object("displayText", text("People's Alliance"))),
                "de",
                cell(object("displayText", text("Volksbund"))))));
    acceptJurisdiction(text("law"));
    acceptObject("jurisdiction", link(LAW, "libs/records/jurisdictions/nyx/peoplesalliance"));

    P4kStarmapProfile profile = build().profile();
    assertThat(profile.jurisdiction()).isEqualTo(stated("peoplesalliance"));
    assertThat(profile.jurisdictionName()).isEqualTo(stated("People's Alliance"));
    assertThat(profile.jurisdictionNameDe()).isEqualTo(stated("Volksbund"));
  }

  @Test
  void aJurisdictionWithoutAGermanName_statesTheEnglishOneAlone() {
    acceptText(
        "law",
        cell(
            object(
                "en",
                cell(object("displayText", encrypted("\"Ungoverned\""))),
                "de",
                cell(object("displayText", ABSENT)))));
    acceptJurisdiction(text("law"));
    acceptObject("jurisdiction", link(LAW, "x/unclaimedspace"));

    P4kStarmapProfile profile = build().profile();
    assertThat(profile.jurisdictionName())
        .isEqualTo(new P4kSourced<>("Ungoverned", P4kValueOrigin.ENCRYPTED));
    assertThat(profile.jurisdictionNameDe()).isEqualTo(P4kSourced.absent());
  }

  @Test
  void aJurisdictionWithoutARow_isUnnamed_andOnlyAnObjectWithoutOneStatesThatItHasNoName() {
    acceptJurisdiction(UNREADABLE);
    acceptObject("jurisdiction", link(UNLISTED, "x/derived"));
    acceptObject("jurisdiction", ABSENT);
    acceptObject("jurisdiction", UNREADABLE);
    acceptObject("jurisdiction", link(LAW, "x/law"));

    assertThat(objects())
        .extracting(object -> object.profile().jurisdictionName().gap())
        .containsExactly(P4kGap.UNKNOWN, P4kGap.UNSTATED, P4kGap.UNKNOWN, P4kGap.UNREADABLE);
    assertThat(objects().getFirst().profile().jurisdiction()).isEqualTo(stated("derived"));
  }

  private void acceptJurisdiction(@NotNull String name) {
    jurisdictions.accept(read(object("guid", text(LAW), "name", name)));
  }

  @Test
  void anObjectWithoutAnEnglishName_tellsWhy() {
    acceptText("read", cell(object("en", cell(object("displayText", text("Lorville"))))));
    acceptText("untranslated", cell(object("en", ABSENT)));
    acceptText("unreadText", UNREADABLE);
    acceptText("unreadEnglish", cell(object("en", UNREADABLE)));
    acceptText("unreadDisplay", cell(object("en", cell(object("displayText", UNREADABLE)))));
    acceptObject("name", text("read"));
    acceptObject("name", ABSENT);
    acceptObject("name", text("untranslated"));
    acceptObject("name", UNREADABLE);
    acceptObject("name", text("unreadText"));
    acceptObject("name", text("unreadEnglish"));
    acceptObject("name", text("unreadDisplay"));
    acceptObject("name", text("unlisted"));

    assertThat(objects())
        .extracting(P4kStarmapObjectDto::nameGap)
        .containsExactly(
            null,
            P4kGap.UNSTATED,
            P4kGap.UNSTATED,
            P4kGap.UNREADABLE,
            P4kGap.UNREADABLE,
            P4kGap.UNREADABLE,
            P4kGap.UNREADABLE,
            P4kGap.UNREADABLE);
  }

  /**
   * Hands a text to the text table.
   *
   * @param id its id
   * @param translations the cell of its translations
   */
  private void acceptText(@NotNull String id, @NotNull String translations) {
    texts.accept(read(object("id", text(id), "translations", translations)));
  }

  @Test
  void aPlacedBody_statesItsSurfaceRadius_andAPlaceWithoutOneStatesNone() {
    acceptObject();
    assertThat(build().profile().bodyRadius()).isEqualTo(P4kSourced.absent());

    starmap.accept(
        P4kReducedStarmap.PLACEMENTS,
        read(object("objectGuid", text(OBJECT), "planetRadius", number(325000))));

    assertThat(build().profile().bodyRadius()).isEqualTo(stated(325000.0));
  }

  private void acceptAmenity(@NotNull String guid, @NotNull String name) {
    amenities.accept(read(object("guid", text(guid), "name", name)));
  }

  @NotNull
  private static String link(@NotNull String guid, @NotNull String recordPath) {
    return cell(object("guid", text(guid), "recordPath", text(recordPath)));
  }

  private void acceptType(@NotNull String destination, @NotNull String ignored) {
    starmap.accept(
        P4kReducedStarmap.TYPES,
        read(
            object(
                "guid",
                text(TYPE),
                "name",
                text("Planet"),
                "validQuantumTravelDestination",
                cell(destination),
                "ignoreAsRoutingObstacle",
                ignored)));
  }

  /**
   * Hands an object of the type to the part.
   *
   * @param fields the names and cells of its other fields
   */
  private void acceptObject(@NotNull String... fields) {
    String[] all = new String[fields.length + 4];
    all[0] = "guid";
    all[1] = text(OBJECT);
    all[2] = "type";
    all[3] = cell(object("guid", text(TYPE)));
    System.arraycopy(fields, 0, all, 4, fields.length);
    starmap.accept(P4kReducedStarmap.OBJECTS, read(object(all)));
  }

  @NotNull
  private P4kStarmapObjectDto build() {
    return objects().getFirst();
  }

  @NotNull
  private List<P4kStarmapObjectDto> objects() {
    return starmap.build(
        texts, new P4kReducedStorage(), new P4kReducedJumpPoints(), amenities, jurisdictions, true);
  }

  @NotNull
  private static JsonNode read(@NotNull String json) {
    return MAPPER.readTree(json);
  }

  @NotNull
  private static <V> P4kSourced<V> stated(@NotNull V value) {
    return new P4kSourced<>(value, P4kValueOrigin.UNENCRYPTED);
  }
}
