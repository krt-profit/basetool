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

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.openpdf.text.Document;
import org.openpdf.text.pdf.PdfDate;
import org.openpdf.text.pdf.PdfDictionary;
import org.openpdf.text.pdf.PdfName;
import org.openpdf.text.pdf.PdfWriter;
import org.openpdf.text.xml.xmp.DublinCoreSchema;
import org.openpdf.text.xml.xmp.XmpArray;
import org.openpdf.text.xml.xmp.XmpBasicSchema;
import org.openpdf.text.xml.xmp.XmpSchema;

/**
 * Writes the file-level part of every backend PDF through OpenPDF's PDF/A-4 (ISO 19005-4:2020) and
 * PDF/UA-2 (ISO 14289-2:2024) modes on PDF 2.0 (REQ-API-026, REQ-API-029, ADR-0409, ADR-0410), and
 * adds what the modes leave to the application: the generation instant as every date, the sRGB
 * output intent, {@code dc:language}, {@code xmp:MetadataDate} and the declarations of both
 * Well-Tagged PDF 1.0 conformance levels.
 *
 * <p>In PDF/A-4 mode OpenPDF writes no {@code Info} dictionary and builds the XMP packet from the
 * document properties; in PDF/UA-2 mode it tags the document, has the viewer show the title and
 * refuses to close a file without a title or a language.
 */
public final class PdfConformanceProfile {

  /** BCP 47 tag of the language every backend PDF is written in. */
  public static final String LANGUAGE = "de";

  /** The generator named in {@code xmp:CreatorTool} and as claimant of the PDF Declarations. */
  public static final String CREATOR_TOOL = "Profit Basetool";

  /** PDF Declaration of the WTPDF 1.0 conformance level for accessibility (WTPDF 6.1.3). */
  public static final String WTPDF_ACCESSIBILITY =
      "http://pdfa.org/declarations/wtpdf#accessibility1.0";

  /** PDF Declaration of the WTPDF 1.0 conformance level for reuse (WTPDF 6.1.2). */
  public static final String WTPDF_REUSE = "http://pdfa.org/declarations/wtpdf#reuse1.0";

  /** Namespace of the Dublin Core schema, for the {@code dc:language} description. */
  private static final String DC_XMLNS =
      "xmlns:"
          + DublinCoreSchema.DEFAULT_XPATH_ID
          + "=\""
          + DublinCoreSchema.DEFAULT_XPATH_URI
          + "\"";

  /** Namespace of the PDF Declarations schema, as WTPDF 6.1 and veraPDF spell it. */
  private static final String PDFD_XMLNS = "xmlns:pdfd=\"http://pdfa.org/declarations/\"";

  /** ICC registry name and output condition of the sRGB characterisation. */
  private static final String SRGB_CONDITION = "sRGB IEC61966-2.1";

  private static final String ICC_REGISTRY = "http://www.color.org";

  /** The JDK's sRGB display profile, the output intent of the DeviceRGB colours every page uses. */
  private static final ICC_Profile SRGB = ICC_Profile.getInstance(ColorSpace.CS_sRGB);

  /** The {@code pdfd:claimDate} form of the PDF Declarations specification. */
  private static final DateTimeFormatter CLAIM_DATE =
      DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneOffset.UTC);

  private PdfConformanceProfile() {}

  /**
   * Puts the writer into the PDF/A-4 and PDF/UA-2 modes and sets the language, the document
   * properties and the XMP schemas OpenPDF does not write; called before the document opens.
   *
   * @param document the unopened document
   * @param writer the writer of the document
   * @param title the document title, as the reader sees it
   * @param generatedAt the generation instant, used for every date the file carries
   */
  public static void beforeOpen(
      @NotNull Document document,
      @NotNull PdfWriter writer,
      @NotNull String title,
      @NotNull Instant generatedAt) {
    writer.setPDFXConformance(PdfWriter.PDFA4);
    writer.setPDFUAConformance(PdfWriter.PDFUA2);
    writer.setLanguage(LANGUAGE);
    document.addTitle(title);
    document.addCreator(CREATOR_TOOL);

    Instant stamp = generatedAt.truncatedTo(ChronoUnit.SECONDS);
    PdfDate date = new PdfDate(GregorianCalendar.from(stamp.atZone(ZoneOffset.UTC)));
    PdfDictionary info = writer.getInfo();
    info.put(PdfName.CREATIONDATE, date);
    info.put(PdfName.MODDATE, date);

    XmpBasicSchema metadataDate = new XmpBasicSchema();
    metadataDate.addMetaDataDate(stamp.toString());
    writer.addXmpSchema(new Language());
    writer.addXmpSchema(metadataDate);
    writer.addXmpSchema(
        new Declarations(List.of(WTPDF_ACCESSIBILITY, WTPDF_REUSE), CLAIM_DATE.format(stamp)));
  }

  /**
   * Adds the sRGB output intent of the DeviceRGB colours every page uses; called once the document
   * is open, since the ICC profile is written into the file body.
   *
   * @param writer the writer of the open document
   */
  public static void afterOpen(@NotNull PdfWriter writer) {
    try {
      writer.setOutputIntents(SRGB_CONDITION, SRGB_CONDITION, ICC_REGISTRY, null, SRGB);
    } catch (IOException failure) {
      throw new UncheckedIOException("sRGB output intent could not be written", failure);
    }
  }

  /** The {@code dc:language} bag, a description beside the Dublin Core one OpenPDF writes. */
  private static final class Language extends XmpSchema {

    private static final long serialVersionUID = 1L;

    private Language() {
      super(DC_XMLNS);
      XmpArray languages = new XmpArray(XmpArray.UNORDERED);
      languages.add(LANGUAGE);
      setProperty(DublinCoreSchema.LANGUAGE, languages);
    }
  }

  /**
   * The PDF Declarations of the document: one {@code pdfd:declarations} bag whose resources name
   * the declared profile and who claims it when.
   */
  private static final class Declarations extends XmpSchema {

    private static final long serialVersionUID = 1L;

    private Declarations(@NotNull List<String> conformsTo, @NotNull String claimDate) {
      super(PDFD_XMLNS);
      String claim =
          "<pdfd:claimData><rdf:Bag><rdf:li rdf:parseType=\"Resource\"><pdfd:claimBy>"
              + escape(CREATOR_TOOL)
              + "</pdfd:claimBy><pdfd:claimDate>"
              + escape(claimDate)
              + "</pdfd:claimDate></rdf:li></rdf:Bag></pdfd:claimData>";
      String bag =
          conformsTo.stream()
              .map(uri ->
                  "<rdf:li rdf:parseType=\"Resource\"><pdfd:conformsTo>"
                      + escape(uri)
                      + "</pdfd:conformsTo>"
                      + claim
                      + "</rdf:li>")
              .collect(Collectors.joining("", "<rdf:Bag>", "</rdf:Bag>"));
      // A structured value: stored as markup, bypassing the text escaping of setProperty.
      put("pdfd:declarations", bag);
    }
  }
}
