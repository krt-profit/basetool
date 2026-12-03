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

package de.greluc.krt.profit.basetool.backend.platform.internal.pdf;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.platform.api.pdf.KrtPdfDocument;
import de.greluc.krt.profit.basetool.backend.support.BackendMessages;
import de.greluc.krt.profit.basetool.backend.support.PdfText;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfReader;

/**
 * Pins where every backend PDF takes its generation instant from (REQ-API-026): the injected clock
 * feeds the footer line, printed in UTC whatever zone the clock carries, and every date of the
 * file.
 */
class TaggedKrtPdfDocumentsTest {

  /** A clock whose zone would move the footer to the next day if the footer used it. */
  private static final Clock BERLIN_NEW_YEARS_EVE =
      Clock.fixed(Instant.parse("2030-12-31T23:59:30Z"), ZoneId.of("Europe/Berlin"));

  private static byte[] pdf;

  @BeforeAll
  static void render() throws IOException {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      try (KrtPdfDocument krt =
          new TaggedKrtPdfDocuments(BackendMessages.bundle(), BERLIN_NEW_YEARS_EVE)
              .open(out, "UHRZEIT")) {
        krt.note("Inhalt");
        krt.footer();
      }
      pdf = out.toByteArray();
    }
  }

  @Test
  void theFooterPrintsTheClockInstantInUtc() throws IOException {
    assertThat(PdfText.of(pdf))
        .contains("Generiert von Profit Basetool am 31.12.2030 23:59 UTC")
        .doesNotContain("01.01.2031");
  }

  @Test
  void everyDateOfTheFileIsTheClockInstant() throws IOException {
    PdfReader reader = new PdfReader(pdf);
    try {
      assertThat(reader.getTrailer().getAsDict(PdfName.INFO).getAsString(PdfName.MODDATE))
          .hasToString("D:20301231235930Z");
      assertThat(new String(reader.getMetadata(), StandardCharsets.UTF_8))
          .contains("<xmp:CreateDate>2030-12-31T23:59:30Z</xmp:CreateDate>")
          .contains("<xmp:ModifyDate>2030-12-31T23:59:30Z</xmp:ModifyDate>");
    } finally {
      reader.close();
    }
  }
}
