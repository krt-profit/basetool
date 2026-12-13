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

import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogue;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueFormatReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueHead;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kCatalogueReader;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kLoadoutDto;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.P4kStreamedRowLimit;
import de.greluc.krt.profit.basetool.backend.catalogue.internal.p4k.reduced.P4kReducedCatalogueReader;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.jetbrains.annotations.NotNull;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.ObjectMapper;

/**
 * Hands a catalogue to the reader of its format (REQ-P4K-001, ADR-0446): a file whose first field
 * is the envelope's {@code format} goes to the reduced catalogue's reader, every other content to
 * the version-2 reader, which also refuses what is no catalogue at all.
 */
@Component
@RequiredArgsConstructor
public class P4kCatalogueReaders implements P4kCatalogueFormatReader {

  /** The bytes looked at to find the first field; the envelope's first field fits well inside. */
  private static final int PEEK_BYTES = 4096;

  /** The first field of the reduced catalogue's envelope. */
  private static final String ENVELOPE_FIELD = "format";

  private final P4kCatalogueReader catalogueReader;
  private final P4kReducedCatalogueReader reducedReader;
  private final ObjectMapper objectMapper;

  /**
   * Reads the head with the reader of the content's format.
   *
   * @param in the decompressed catalogue
   * @return the head; its format is {@code null} for a shape neither reader accepts
   */
  @NotNull
  @Override
  public P4kCatalogueHead readHead(@NotNull InputStream in) {
    BufferedInputStream peeked = peekable(in);
    return readerOf(peeked).readHead(peeked);
  }

  /**
   * Reads the catalogue with the reader of the content's format.
   *
   * @param in the decompressed catalogue
   * @param heldLimitBytes the most bytes of catalogue JSON the held part may span together
   * @return the catalogue
   */
  @NotNull
  @Override
  public P4kCatalogue read(@NotNull InputStream in, long heldLimitBytes) {
    BufferedInputStream peeked = peekable(in);
    return readerOf(peeked).read(peeked, heldLimitBytes);
  }

  /**
   * Drains the content with the reader of its format, counting the held part and, in a reduced
   * catalogue, measuring every loadout row.
   *
   * @param in the decompressed catalogue
   * @param heldLimitBytes the most bytes of catalogue JSON the held part may span together
   * @param loadoutRows the limit one loadout row is measured against
   * @throws IOException when the stream cannot be read
   */
  @Override
  public void drain(
      @NotNull InputStream in, long heldLimitBytes, @NotNull P4kStreamedRowLimit loadoutRows)
      throws IOException {
    BufferedInputStream peeked = peekable(in);
    readerOf(peeked).drain(peeked, heldLimitBytes, loadoutRows);
  }

  /**
   * Streams the loadouts with the reader of the content's format.
   *
   * @param in the decompressed catalogue
   * @param action receives each loadout in catalogue order
   */
  @Override
  public void readLoadouts(@NotNull InputStream in, @NotNull Consumer<P4kLoadoutDto> action) {
    BufferedInputStream peeked = peekable(in);
    readerOf(peeked).readLoadouts(peeked, action);
  }

  /**
   * Wraps a stream so its beginning can be read twice.
   *
   * @param in the stream
   * @return the buffered stream
   */
  @NotNull
  private static BufferedInputStream peekable(@NotNull InputStream in) {
    return new BufferedInputStream(in, PEEK_BYTES);
  }

  /**
   * Picks the reader by the first field of the root object and rewinds the stream.
   *
   * @param in the buffered stream at its start
   * @return the reader of the content's format
   */
  @NotNull
  private P4kCatalogueFormatReader readerOf(@NotNull BufferedInputStream in) {
    try {
      in.mark(PEEK_BYTES);
      byte[] prefix = in.readNBytes(PEEK_BYTES);
      in.reset();
      return ENVELOPE_FIELD.equals(firstField(prefix)) ? reducedReader : catalogueReader;
    } catch (IOException e) {
      throw new UncheckedIOException("Reading the start of a catalogue failed.", e);
    }
  }

  /**
   * Reads the name of the root object's first field from the start of the content.
   *
   * @param prefix the first bytes of the content
   * @return the field name, or an empty string when the prefix does not start with one
   */
  @NotNull
  private String firstField(byte @NotNull [] prefix) {
    try (JsonParser parser = objectMapper.createParser(prefix)) {
      if (parser.nextToken() == JsonToken.START_OBJECT
          && parser.nextToken() == JsonToken.PROPERTY_NAME) {
        return parser.currentName();
      }
      return "";
    } catch (JacksonException _) {
      return "";
    }
  }
}
