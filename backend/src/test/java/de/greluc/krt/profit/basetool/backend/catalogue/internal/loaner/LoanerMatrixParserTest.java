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

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

/** Reads the article body into rows as written and refuses every reshaped body (REQ-HANGAR-022). */
class LoanerMatrixParserTest {

  private static final String HEADER =
      "<table><thead><tr><th>YOUR SHIP</th><th>OUR LOANER(S)</th></tr></thead><tbody>";
  private static final String FOOT = "</tbody></table>";

  private final LoanerMatrixParser parser = new LoanerMatrixParser();

  @Test
  void theRecordedBodyYieldsEveryRowAsWrittenWithTheStampAndTheRedMarks() throws IOException {
    LoanerMatrixParse parse = parser.parse(recordedBody());

    assertThat(parse).isInstanceOf(LoanerMatrixParse.Parsed.class);
    LoanerMatrixParse.Parsed parsed = (LoanerMatrixParse.Parsed) parse;
    assertThat(parsed.stamp())
        .isEqualTo("Last Updated: November 12th, 2026 | 4.10.3-live.13165946");
    assertThat(parsed.rows())
        .containsExactly(
            row("600i Explorer and Executive", false, "325a", "Mustang Alpha"),
            row("Carrack w/ C8X / Carrack Expedition w/C8X", false, "C8X Pisces Expedition"),
            row("Hull D, E", false, "Hull C", "Arrow"),
            row("Idris-M & P", false, "Constellation Andromeda", "F7C-M Super Hornet"),
            row("Mantis", true, "Guardian QI"),
            row("Nautilus", false, "Polaris", "Mole"),
            row("Pulse (+ LX)", false, "Mustang Alpha"),
            row("SRV", false, "Mustang Alpha"),
            row("S-65 Stingray", true, "Starfarer"),
            row("X1 (+ Velocity, Force)", false, "Mustang Alpha"));
  }

  @Test
  void aBodyWithoutTheStampLineStillYieldsItsRows() {
    LoanerMatrixParse parse =
        parser.parse(HEADER + "<tr><td>Odin</td><td>Idris-P, Javelin</td></tr>" + FOOT);

    assertThat(parse)
        .isEqualTo(
            new LoanerMatrixParse.Parsed(null, List.of(row("Odin", false, "Idris-P", "Javelin"))));
  }

  @Test
  void lineBreaksSeparateLoanersLikeCommasAndEmptyItemsAreNotLoaners() {
    LoanerMatrixParse parse =
        parser.parse(
            HEADER + "<tr><td>Odin</td><td>Idris-P<br>Javelin,<p>Polaris</p>, </td></tr>" + FOOT);

    assertThat(((LoanerMatrixParse.Parsed) parse).rows())
        .containsExactly(row("Odin", false, "Idris-P", "Javelin", "Polaris"));
  }

  @Test
  void aShipWithAnEmptyLoanerCellKeepsItsRowWithoutLoaners() {
    LoanerMatrixParse parse = parser.parse(HEADER + "<tr><td>Odin</td><td> </td></tr>" + FOOT);

    assertThat(((LoanerMatrixParse.Parsed) parse).rows()).containsExactly(row("Odin", false));
  }

  @Test
  void entitiesAreDecodedAndMarkupNeverReachesTheText() {
    LoanerMatrixParse parse =
        parser.parse(
            HEADER
                + "<tr><td><b>Ship</b> &lt;script&gt; &#8211; &#x41;&quot;</td>"
                + "<td><a href=\"x\">Loaner</a> &bogus;</td></tr>"
                + FOOT);

    assertThat(((LoanerMatrixParse.Parsed) parse).rows())
        .containsExactly(row("Ship <script> \u2013 A\"", false, "Loaner &bogus;"));
  }

  @Test
  void aNumericReferenceBeyondTheCodeSpaceDecodesToTheReplacementCharacter() {
    LoanerMatrixParse parse =
        parser.parse(
            HEADER + "<tr><td>Odin &#xFFFFFFFF; &#99999999;</td><td>Idris-P</td></tr>" + FOOT);

    String replacement = Character.toString(0xFFFD);
    assertThat(((LoanerMatrixParse.Parsed) parse).rows())
        .containsExactly(row("Odin " + replacement + " " + replacement, false, "Idris-P"));
  }

  @Test
  void scriptAndStyleContentAndCommentsAreSkipped() {
    LoanerMatrixParse parse =
        parser.parse(
            "<script>var t = '<table>';</script><style>td{}</style><!-- <table> -->"
                + HEADER
                + "<tr><td>Odin</td><td>Idris-P</td></tr>"
                + FOOT);

    assertThat(((LoanerMatrixParse.Parsed) parse).rows())
        .containsExactly(row("Odin", false, "Idris-P"));
  }

  @Test
  void aHeaderInPlainCellsCountsAndItsCaseDoesNotMatter() {
    LoanerMatrixParse parse =
        parser.parse(
            "<table><tr><td>Your Ship</td><td>Our Loaner(s)</td></tr>"
                + "<tr><td>Odin</td><td>Idris-P</td></tr></table>");

    assertThat(((LoanerMatrixParse.Parsed) parse).rows())
        .containsExactly(row("Odin", false, "Idris-P"));
  }

  @Test
  void aBackgroundColourIsNoRedMarkButAFontColourIs() {
    LoanerMatrixParse parse =
        parser.parse(
            HEADER
                + "<tr><td style=\"background-color: #eee\">Odin</td><td>Idris-P</td></tr>"
                + "<tr><td>Kraken</td><td><font color=\"red\">Polaris</font></td></tr>"
                + FOOT);

    assertThat(((LoanerMatrixParse.Parsed) parse).rows())
        .containsExactly(row("Odin", false, "Idris-P"), row("Kraken", true, "Polaris"));
  }

  @Test
  void anEmptyOrMissingBodyIsReshaped() {
    assertThat(parser.parse("")).isEqualTo(reshaped(LoanerMatrixReshape.NO_TABLE));
    assertThat(parser.parse(null)).isEqualTo(reshaped(LoanerMatrixReshape.NO_TABLE));
  }

  @Test
  void twoTablesAreReshaped() {
    assertThat(
            parser.parse(
                HEADER + "<tr><td>Odin</td><td>Idris-P</td></tr>" + FOOT + "<table></table>"))
        .isEqualTo(reshaped(LoanerMatrixReshape.TABLE_COUNT));
  }

  @Test
  void aNestedTableIsReshaped() {
    assertThat(
            parser.parse(
                HEADER
                    + "<tr><td>Odin</td><td><table><tr><td>x</td></tr></table></td></tr>"
                    + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.TABLE_COUNT));
  }

  @Test
  void aWrongHeaderIsReshaped() {
    assertThat(
            parser.parse(
                "<table><thead><tr><th>SHIP</th><th>LOANERS</th></tr></thead>"
                    + "<tr><td>Odin</td><td>Idris-P</td></tr></table>"))
        .isEqualTo(reshaped(LoanerMatrixReshape.HEADER));
    assertThat(
            parser.parse(
                "<table><tr><th>YOUR SHIP</th><th>OUR LOANER(S)</th><th>NOTE</th></tr>"
                    + "<tr><td>Odin</td><td>Idris-P</td></tr></table>"))
        .isEqualTo(reshaped(LoanerMatrixReshape.HEADER));
  }

  @Test
  void aTableWithoutBodyRowsIsReshaped() {
    assertThat(parser.parse(HEADER + FOOT)).isEqualTo(reshaped(LoanerMatrixReshape.NO_ROWS));
  }

  @Test
  void aRowWithoutExactlyTwoCellsOrWithoutAShipIsReshaped() {
    assertThat(parser.parse(HEADER + "<tr><td>Odin</td></tr>" + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.ROW_SHAPE));
    assertThat(parser.parse(HEADER + "<tr><td>Odin</td><td>A</td><td>B</td></tr>" + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.ROW_SHAPE));
    assertThat(parser.parse(HEADER + "<tr><td>&nbsp;</td><td>Idris-P</td></tr>" + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.ROW_SHAPE));
  }

  @Test
  void aBodyOverOneMebibyteIsReshaped() {
    String body = HEADER + "<tr><td>Odin</td><td>Idris-P</td></tr>" + FOOT;
    String padding = "x".repeat(LoanerMatrixParser.MAX_BODY_BYTES - body.length() + 1);

    assertThat(parser.parse(body + padding))
        .isEqualTo(reshaped(LoanerMatrixReshape.BODY_TOO_LARGE));
    assertThat(parser.parse(body + padding.substring(1)))
        .isInstanceOf(LoanerMatrixParse.Parsed.class);
  }

  @Test
  void moreThanTwoHundredRowsAreReshaped() {
    String rows = "<tr><td>Odin</td><td>Idris-P</td></tr>";

    assertThat(parser.parse(HEADER + rows.repeat(LoanerMatrixParser.MAX_ROWS + 1) + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.TOO_MANY_ROWS));
    assertThat(parser.parse(HEADER + rows.repeat(LoanerMatrixParser.MAX_ROWS) + FOOT))
        .isInstanceOf(LoanerMatrixParse.Parsed.class);
  }

  @Test
  void aCellOverTwoHundredCharactersIsReshaped() {
    String limit = "a".repeat(LoanerMatrixParser.MAX_TEXT_LENGTH);

    assertThat(parser.parse(HEADER + "<tr><td>" + limit + "b</td><td>Idris-P</td></tr>" + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.CELL_TOO_LONG));
    assertThat(parser.parse(HEADER + "<tr><td>Odin</td><td>" + limit + ",b</td></tr>" + FOOT))
        .isEqualTo(reshaped(LoanerMatrixReshape.CELL_TOO_LONG));
    assertThat(parser.parse(HEADER + "<tr><td>" + limit + "</td><td>Idris-P</td></tr>" + FOOT))
        .isInstanceOf(LoanerMatrixParse.Parsed.class);
  }

  @Test
  void aStampOverTwoHundredCharactersIsReshaped() {
    String body =
        "<p>Last Updated: "
            + "a".repeat(LoanerMatrixParser.MAX_TEXT_LENGTH)
            + "</p>"
            + HEADER
            + "<tr><td>Odin</td><td>Idris-P</td></tr>"
            + FOOT;

    assertThat(parser.parse(body)).isEqualTo(reshaped(LoanerMatrixReshape.CELL_TOO_LONG));
  }

  private static LoanerMatrixRowText row(String ship, boolean marked, String... loaners) {
    return new LoanerMatrixRowText(ship, List.of(loaners), marked);
  }

  private static LoanerMatrixParse reshaped(LoanerMatrixReshape reason) {
    return new LoanerMatrixParse.Reshaped(reason);
  }

  private String recordedBody() throws IOException {
    try (InputStream in =
        getClass().getResourceAsStream("/catalogue/loaner/rsi-loaner-article-body.html")) {
      return new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
    }
  }
}
