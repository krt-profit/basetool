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

import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.ENCRYPTED;
import static de.greluc.krt.profit.basetool.backend.catalogue.api.P4kValueOrigin.UNENCRYPTED;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kGap;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kSourced;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The value shapes of the reduced catalogue (REQ-P4K-003). */
class P4kReducedCellsTest {

  private static final JsonMapper MAPPER = JsonMapper.builder().build();

  /** A record GUID the links point at. */
  private static final String GUID = "00ab31a0-7de2-44f7-a567-7ff88fdbad49";

  /** The marker p4kx writes on each sourced cell. */
  private static final String MARKER = "containsEncryptedSource";

  @NotNull
  private static JsonNode json(@NotNull String text) {
    return MAPPER.readTree(text.replace('\'', '"'));
  }

  @NotNull
  private static String cell(@NotNull String value, boolean encrypted) {
    return "{'state':'present','value':" + value + ",'containsEncryptedSource':" + encrypted + "}";
  }

  @Test
  void aPresentCell_yieldsItsValue_andNestedCellsUnwrap() {
    assertThat(P4kReducedCells.text(json(cell("'Bengal'", false)))).isEqualTo("Bengal");
    assertThat(P4kReducedCells.number(json(cell(cell("2.5", false), false)))).isEqualTo(2.5);
  }

  @Test
  void anAbsentCell_yieldsNoValue() {
    JsonNode absent = json("{'state':'absent','containsEncryptedSource':false}");

    assertThat(P4kReducedCells.value(absent).isMissingNode()).isTrue();
    assertThat(P4kReducedCells.text(absent)).isNull();
    assertThat(P4kReducedCells.number(absent)).isNull();
    assertThat(P4kReducedCells.list(absent)).isEmpty();
    assertThat(P4kReducedLists.texts(absent).value()).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {"absent", "null", "unreadable", "unsupported", "invalid"})
  void aCellWhoseStateIsNotPresent_yieldsNoValue_evenWhenItHoldsOne(String state) {
    JsonNode cell = json("{'state':'" + state + "','value':-1,'containsEncryptedSource':false}");

    assertThat(P4kReducedCells.value(cell).isMissingNode()).isTrue();
    assertThat(P4kReducedCells.number(cell)).isNull();
    assertThat(P4kReducedCells.number(json(cell(cell.toString(), false)))).isNull();
  }

  @Test
  void onlyACellFlaggedSo_isEncrypted() {
    assertThat(P4kReducedCells.encrypted(json(cell("1", true)))).isTrue();
    assertThat(P4kReducedCells.encrypted(json(cell("1", false)))).isFalse();
    assertThat(P4kReducedCells.encrypted(json("{'value':1,'containsEncryptedSource':true}")))
        .isFalse();
    assertThat(P4kReducedCells.encrypted(null)).isFalse();
  }

  @Test
  void aNumber_isReadFromEveryShapeTheCatalogueWrites() {
    assertThat(P4kReducedCells.number(json("12.25"))).isEqualTo(12.25);
    assertThat(P4kReducedCells.number(json("'-1.5e3'"))).isEqualTo(-1500.0);
    assertThat(P4kReducedCells.number(json("{'type':'f32','value':0.5}"))).isEqualTo(0.5);
    assertThat(P4kReducedCells.number(json("{'type':'f32','finite':3}"))).isEqualTo(3.0);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "{'type':'f32','finite':null}",
        "'NaN'",
        "'12 m'",
        "'1e400'",
        "1e400",
        "{'type':'f64','value':'-1e400'}",
        "true",
        "[1]"
      })
  void aNonFiniteOrNonNumericValue_isNoNumber(String value) {
    assertThat(P4kReducedCells.number(json(value))).isNull();
  }

  @Test
  void aWholeNumber_acceptsIntegralValuesOnly() {
    assertThat(P4kReducedCells.whole(json("88196"))).isEqualTo(88_196L);
    assertThat(P4kReducedCells.whole(json("3.0"))).isEqualTo(3L);
    assertThat(P4kReducedCells.whole(json("3.5"))).isNull();
    assertThat(P4kReducedCells.whole(json("1e30"))).isNull();
    assertThat(P4kReducedCells.integer(json("4294967296"))).isNull();
    assertThat(P4kReducedCells.integer(json("'7'"))).isEqualTo(7);
  }

  @Test
  void aLink_yieldsTheGuidOfAPresentTargetOnly() {
    assertThat(P4kReducedCells.link(json("'" + GUID + "'"))).isEqualTo(GUID);
    assertThat(P4kReducedCells.link(json("{'guid':'" + GUID + "','status':'present'}")))
        .isEqualTo(GUID);
    assertThat(P4kReducedCells.link(json("{'guid':'" + GUID + "','status':'dangling'}"))).isNull();
    assertThat(P4kReducedCells.link(json("{'kind':'record','value':{'guid':'" + GUID + "'}}")))
        .isEqualTo(GUID);
    assertThat(P4kReducedCells.link(json("{'kind':'tag','value':'" + GUID + "'}"))).isNull();
    assertThat(P4kReducedCells.link(json("17"))).isNull();
  }

  @Test
  void aListOfLinks_keepsItsOrder_andReadsADanglingLinkAsNull() {
    JsonNode links =
        json(
            "["
                + cell("'" + GUID + "'", false)
                + ",{'guid':'"
                + GUID
                + "','status':'dangling'},{'kind':'record','value':'"
                + GUID
                + "'}]");

    assertThat(P4kReducedLists.links(links).value()).containsExactly(GUID, null, GUID);
    assertThat(P4kReducedLists.links(json("'" + GUID + "'")).value()).isNull();
  }

  @Test
  void aTextNoColumnStores_cannotBeRead() {
    JsonNode text = json(cell("'a\\u0000b'", false));

    assertThat(P4kReducedCells.value(text).stringValue()).isEqualTo("a\0b");
    assertThat(P4kReducedCells.text(text)).isNull();
    assertThat(P4kReducedCells.sourcedText(text).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedLists.texts(json("['editable','\\u0000']")).gap())
        .isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void aListOfTextsWithAnEntryThatIsNone_cannotBeRead() {
    assertThat(
            P4kReducedLists.texts(json("['editable'," + cell("'uneditable'", false) + "]")).value())
        .containsExactly("editable", "uneditable");
    assertThat(P4kReducedLists.texts(json("['editable',3]")).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedLists.texts(json("['editable',null]")).gap()).isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void theInnermostCell_decidesAValuesOrigin() {
    assertThat(P4kReducedCells.origin(json(cell("1", false)))).isEqualTo(UNENCRYPTED);
    assertThat(P4kReducedCells.origin(json(cell("1", true)))).isEqualTo(ENCRYPTED);
    assertThat(P4kReducedCells.origin(json(cell(cell("1", false), true)))).isEqualTo(UNENCRYPTED);
    assertThat(P4kReducedCells.origin(json(cell(cell("1", true), false)))).isEqualTo(ENCRYPTED);
  }

  @Test
  void aValueWithoutAProvenMarker_isEncrypted() {
    assertThat(P4kReducedCells.origin(json("{'state':'present','value':1,'" + MARKER + "':null}")))
        .isEqualTo(ENCRYPTED);
    assertThat(P4kReducedCells.origin(json("{'state':'present','value':1}"))).isEqualTo(ENCRYPTED);
    assertThat(P4kReducedCells.origin(json("1"))).isEqualTo(ENCRYPTED);
    assertThat(P4kReducedCells.origin(null)).isEqualTo(ENCRYPTED);
  }

  @Test
  void aRow_isUnencryptedOnlyWhenEveryCellInItIs() {
    String clean = cell("1", false);
    String nested = cell(cell("'x'", false), false);

    assertThat(P4kReducedCells.strictest(json("{'a':" + clean + ",'b':[" + nested + "]}")))
        .isEqualTo(UNENCRYPTED);
    assertThat(
            P4kReducedCells.strictest(
                json("{'a':" + clean + ",'b':[" + cell(cell("2", true), false) + "]}")))
        .isEqualTo(ENCRYPTED);
    assertThat(
            P4kReducedCells.strictest(
                json(
                    "{'a':" + clean + ",'b':{'state':'present','value':2,'" + MARKER + "':null}}")))
        .isEqualTo(ENCRYPTED);
    assertThat(P4kReducedCells.strictest(json("{'a':1}"))).isEqualTo(ENCRYPTED);
    assertThat(P4kReducedCells.strictest(null)).isEqualTo(ENCRYPTED);
  }

  @Test
  void aSourcedReader_pairsTheValueWithTheOriginOfItsCell() {
    assertThat(P4kReducedCells.sourcedText(json(cell("'Bengal'", false))))
        .isEqualTo(new P4kSourced<>("Bengal", UNENCRYPTED));
    assertThat(P4kReducedCells.sourcedNumber(json(cell("2.5", true))))
        .isEqualTo(new P4kSourced<>(2.5, ENCRYPTED));
    assertThat(P4kReducedCells.sourcedInteger(json(cell("3", false))))
        .isEqualTo(new P4kSourced<>(3, UNENCRYPTED));
    assertThat(
            P4kReducedCells.sourcedLink(
                json(
                    "{'kind':'record','value':"
                        + cell(
                            "{'guid':" + cell("'" + GUID + "'", false) + ",'status':'present'}",
                            true)
                        + "}")))
        .isEqualTo(new P4kSourced<>(GUID, UNENCRYPTED));
    assertThat(P4kReducedCells.sourcedText(json("{'state':'absent','" + MARKER + "':false}")))
        .isEqualTo(P4kSourced.absent());
  }

  @Test
  void aLinkToARecordTheGameDoesNotHave_isDangling_andOutdatesAStoredLink() {
    P4kSourced<String> dangling = P4kSourced.missing(P4kGap.DANGLING);
    String link = "{'guid':'" + GUID + "','status':'dangling'}";

    assertThat(P4kReducedCells.sourcedLink(json(link))).isEqualTo(dangling);
    assertThat(P4kReducedCells.sourcedLink(json("{'kind':'record','value':" + link + "}")))
        .isEqualTo(dangling);
    assertThat(dangling.keepsStored()).isFalse();
    assertThat(dangling.isConfirmed()).isFalse();
  }

  @ParameterizedTest
  @ValueSource(strings = {"null", "absent"})
  void aRecordLinkWhoseCellStatesNone_isAbsent(String state) {
    String cell = "{'state':'" + state + "','value':null,'containsEncryptedSource':false}";

    assertThat(P4kReducedCells.sourcedLink(json("{'kind':'record','value':" + cell + "}")))
        .isEqualTo(P4kSourced.absent());
  }

  @Test
  void aLinkOfAnotherForm_orOfAStatusNobodyKnows_cannotBeRead() {
    for (String link :
        List.of(
            "7",
            "{'status':'present','guid':7}",
            "{'status':'moved','guid':'" + GUID + "'}",
            "{'kind':'record','value':5}")) {
      assertThat(P4kReducedCells.sourcedLink(json(link)))
          .as(link)
          .isEqualTo(P4kSourced.missing(P4kGap.UNREADABLE));
      assertThat(P4kReducedLists.links(json("['" + GUID + "'," + link + "]")).gap())
          .as(link)
          .isEqualTo(P4kGap.UNREADABLE);
    }
  }

  @Test
  void aLinkWhoseTextIsNoGuid_cannotBeRead() {
    P4kSourced<String> unreadable = P4kSourced.missing(P4kGap.UNREADABLE);

    assertThat(P4kReducedCells.sourcedLink(json(cell("'Aurora'", false)))).isEqualTo(unreadable);
    assertThat(P4kReducedCells.sourcedLink(json("{'guid':'1-2-3-4-5','status':'present'}")))
        .isEqualTo(unreadable);
    assertThat(P4kReducedCells.link(json("{'guid':'1-2-3-4-5','status':'present'}"))).isNull();
  }

  @Test
  void aTextUnderAGuidField_thatIsNoGuid_isAnUnreadableCell() {
    assertThat(
            P4kReducedCells.unreadable(
                json(
                    "{'macro':"
                        + cell("{'guid':" + cell("'Aurora'", false) + ",'name':'Aurora'}", false)
                        + ",'ownerGuid':'1-2-3-4-5','itemGuid':'"
                        + GUID
                        + "','otherGuid':null}"),
                "row"))
        .containsExactly("row.macro.guid", "row.ownerGuid");
  }

  @Test
  void aMissingValue_saysWhetherTheSourceLeavesItOut_orItCannotBeRead_orNobodyTells() {
    assertThat(List.of("absent", "null"))
        .allSatisfy(state -> assertThat(gapOf(state)).isEqualTo(P4kGap.UNSTATED));
    assertThat(List.of("unreadable", "unsupported", "invalid"))
        .allSatisfy(state -> assertThat(gapOf(state)).isEqualTo(P4kGap.UNREADABLE));
    assertThat(P4kReducedCells.gap(json(cell("'text'", false)))).isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedCells.gap(null)).isEqualTo(P4kGap.UNKNOWN);
  }

  @Test
  void theUnreadableCells_areListedByTheirPath_nestedOnesAndArrayElementsIncluded() {
    String unreadable = "{'state':'unreadable','value':null,'" + MARKER + "':false}";
    String absent = "{'state':'absent','value':null,'" + MARKER + "':false}";

    assertThat(
            P4kReducedCells.unreadable(
                json(
                    "{'a':"
                        + cell("{'b':[" + absent + "," + unreadable + "]}", false)
                        + ",'c':"
                        + unreadable
                        + ",'d':"
                        + absent
                        + "}"),
                "row"))
        .containsExactly("row.a.b", "row.c");
    assertThat(P4kReducedCells.unreadable(null, "row")).isEmpty();
  }

  @Test
  void aListOfLinksOrGuidsHoldingATextThatIsNoGuid_isUnreadableAsAWhole() {
    String guid = "'0f000000-0000-4000-8000-00000000b001'";

    assertThat(P4kReducedLists.guids(json("[" + guid + "]")).value()).hasSize(1);
    assertThat(P4kReducedLists.guids(json("[]")).value()).isEmpty();
    assertThat(P4kReducedLists.guids(json("[" + guid + ",'Aurora']")).gap())
        .isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedLists.guids(json("[" + guid + ",3]")).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(P4kReducedLists.links(json("[" + guid + "]")).value()).hasSize(1);
    assertThat(P4kReducedLists.links(json("[" + guid + ",'Aurora']")).gap())
        .isEqualTo(P4kGap.UNREADABLE);
  }

  @Test
  void aSourcedListOfGuids_keepsTheGapOfEachEntry() {
    String unreadable = "{'state':'unreadable','value':null,'" + MARKER + "':false}";
    String first = "11111111-2222-4333-8444-555555555555";
    String second = "99999999-2222-4333-8444-555555555555";
    String entry = cell("'" + first + "'", false);
    String readable = cell("[" + entry + "," + cell("'" + second + "'", false) + "]", false);
    String broken =
        cell("[" + entry + "," + unreadable + "," + cell("'Aurora'", false) + ",null]", false);

    assertThat(P4kReducedLists.sourcedGuids(json(readable)).value())
        .extracting(P4kSourced::value)
        .containsExactly(first, second);
    assertThat(P4kReducedLists.sourcedGuids(json(broken)).value())
        .extracting(P4kSourced::gap)
        .containsExactly(null, P4kGap.UNREADABLE, P4kGap.UNREADABLE, P4kGap.UNREADABLE);
    assertThat(P4kReducedLists.sourcedGuids(json(unreadable)).gap()).isEqualTo(P4kGap.UNREADABLE);
    assertThat(
            P4kReducedLists.sourcedGuids(
                    json("{'state':'null','value':null,'" + MARKER + "':false}"))
                .gap())
        .isEqualTo(P4kGap.UNSTATED);
    assertThat(P4kReducedLists.sourcedGuids(null).gap()).isEqualTo(P4kGap.UNKNOWN);
  }

  private static P4kGap gapOf(String state) {
    return P4kReducedCells.gap(
        json("{'state':'" + state + "','value':null,'" + MARKER + "':false}"));
  }

  @Test
  void aTagText_splitsAtItsWhitespace_withoutRepeats_inTextOrder() {
    assertThat(P4kReducedCells.tags(" $VNCL  LaserCannon\tflightReady LaserCannon "))
        .containsExactly("$VNCL", "LaserCannon", "flightReady");
    assertThat(P4kReducedCells.tags("   ")).isEmpty();
  }
}
