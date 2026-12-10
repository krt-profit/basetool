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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads the RSI article body into the rows of its loaner table as plain text, or refuses a body of
 * another shape (REQ-HANGAR-022).
 *
 * <p>Text is entity-decoded, every run of whitespace becomes one space and the ends are trimmed.
 * The loaner cell's items are split at commas and line breaks; the ship cell stays whole.
 */
@Component
public class LoanerMatrixParser {

  /** Largest body, in UTF-8 bytes, the read accepts. */
  public static final int MAX_BODY_BYTES = 1024 * 1024;

  /** Most table rows below the header the read accepts. */
  public static final int MAX_ROWS = 200;

  /** Longest cell text and "Last Updated" line, in characters, the read accepts. */
  public static final int MAX_TEXT_LENGTH = 200;

  /** The ship column's header. */
  private static final String SHIP_HEADER = "YOUR SHIP";

  /** The loaner column's header. */
  private static final String LOANER_HEADER = "OUR LOANER(S)";

  /** The words that start the article's stamp line. */
  private static final String STAMP_PREFIX = "Last Updated";

  /** Elements that end a run of text, outside the table and inside a cell. */
  private static final Set<String> BLOCK_ELEMENTS =
      Set.of(
          "br",
          "p",
          "div",
          "li",
          "ul",
          "ol",
          "h1",
          "h2",
          "h3",
          "h4",
          "h5",
          "h6",
          "figure",
          "section",
          "blockquote",
          "hr");

  /** Whitespace runs, the non-breaking and other fixed-width spaces included. */
  private static final Pattern WHITESPACE = Pattern.compile("[\\s\\u00A0\\u2007\\u202F\\uFEFF]+");

  /** The separators between two loaners in one cell. */
  private static final Pattern LOANER_SEPARATOR = Pattern.compile("[,\\n]");

  /** An inline {@code color} declaration, a {@code background-color} excluded. */
  private static final Pattern COLOUR_DECLARATION =
      Pattern.compile("(?:^|;)\\s*color\\s*:", Pattern.CASE_INSENSITIVE);

  /**
   * Parses one article body.
   *
   * @param body the article's HTML body, or {@code null} when the article carries none
   * @return the rows with the stamp line, or the first shape rule the body broke
   */
  public @NotNull LoanerMatrixParse parse(@Nullable String body) {
    if (body == null || body.isBlank()) {
      return new LoanerMatrixParse.Reshaped(LoanerMatrixReshape.NO_TABLE);
    }
    if (body.getBytes(StandardCharsets.UTF_8).length > MAX_BODY_BYTES) {
      return new LoanerMatrixParse.Reshaped(LoanerMatrixReshape.BODY_TOO_LARGE);
    }
    Collector collector = new Collector();
    LoanerArticleHtml.scan(body, collector);
    return collector.result();
  }

  /**
   * Collapses whitespace runs to one space and trims the ends.
   *
   * @param text the decoded text
   * @return the plain text
   */
  static @NotNull String plain(@NotNull String text) {
    return WHITESPACE.matcher(text).replaceAll(" ").strip();
  }

  /** One cell while it is read. */
  private static final class Cell {
    private final StringBuilder text = new StringBuilder();
    private boolean marked;
  }

  /** Collects the table's rows and the stamp line while the body is scanned. */
  private static final class Collector implements LoanerArticleHtml.Handler {
    private final List<List<Cell>> rows = new ArrayList<>();
    private final StringBuilder block = new StringBuilder();
    private int tables;
    private int depth;
    private @Nullable List<Cell> row;
    private @Nullable Cell cell;
    private @Nullable String stamp;

    @Override
    public void startTag(@NotNull String name, @NotNull Map<String, String> attributes) {
      if ("table".equals(name)) {
        tables++;
        depth++;
        flushBlock();
        return;
      }
      if (depth == 0) {
        if (BLOCK_ELEMENTS.contains(name)) {
          flushBlock();
        }
        return;
      }
      switch (name) {
        case "tr" -> {
          closeRow();
          row = new ArrayList<>();
        }
        case "td", "th" -> {
          closeCell();
          if (row == null) {
            row = new ArrayList<>();
          }
          cell = new Cell();
          cell.marked = colours(name, attributes);
        }
        default -> {
          if (cell != null) {
            cell.marked |= colours(name, attributes);
            if (BLOCK_ELEMENTS.contains(name)) {
              cell.text.append('\n');
            }
          }
        }
      }
    }

    @Override
    public void endTag(@NotNull String name) {
      if ("table".equals(name)) {
        if (depth == 1) {
          closeRow();
        }
        depth = Math.max(depth - 1, 0);
        return;
      }
      if (depth == 0) {
        if (BLOCK_ELEMENTS.contains(name)) {
          flushBlock();
        }
        return;
      }
      switch (name) {
        case "tr" -> closeRow();
        case "td", "th" -> closeCell();
        default -> {
          if (cell != null && BLOCK_ELEMENTS.contains(name)) {
            cell.text.append('\n');
          }
        }
      }
    }

    @Override
    public void text(@NotNull String text) {
      if (cell != null) {
        cell.text.append(text);
      } else if (depth == 0) {
        block.append(text);
      }
    }

    private void closeCell() {
      if (cell != null && row != null) {
        row.add(cell);
      }
      cell = null;
    }

    private void closeRow() {
      closeCell();
      if (row != null) {
        rows.add(row);
      }
      row = null;
    }

    private void flushBlock() {
      String text = plain(block.toString());
      block.setLength(0);
      if (stamp == null && text.regionMatches(true, 0, STAMP_PREFIX, 0, STAMP_PREFIX.length())) {
        stamp = text;
      }
    }

    private static boolean colours(@NotNull String name, @NotNull Map<String, String> attributes) {
      String style = attributes.get("style");
      return (style != null && COLOUR_DECLARATION.matcher(style).find())
          || ("font".equals(name) && attributes.containsKey("color"));
    }

    private @NotNull LoanerMatrixParse result() {
      closeRow();
      flushBlock();
      if (tables == 0) {
        return reshaped(LoanerMatrixReshape.NO_TABLE);
      }
      if (tables > 1) {
        return reshaped(LoanerMatrixReshape.TABLE_COUNT);
      }
      if (rows.isEmpty() || !isHeader(rows.getFirst())) {
        return reshaped(LoanerMatrixReshape.HEADER);
      }
      List<List<Cell>> body = rows.subList(1, rows.size());
      if (body.isEmpty()) {
        return reshaped(LoanerMatrixReshape.NO_ROWS);
      }
      if (body.size() > MAX_ROWS) {
        return reshaped(LoanerMatrixReshape.TOO_MANY_ROWS);
      }
      if (stamp != null && stamp.length() > MAX_TEXT_LENGTH) {
        return reshaped(LoanerMatrixReshape.CELL_TOO_LONG);
      }
      List<LoanerMatrixRowText> parsed = new ArrayList<>(body.size());
      for (List<Cell> cells : body) {
        if (cells.size() != 2) {
          return reshaped(LoanerMatrixReshape.ROW_SHAPE);
        }
        String ship = plain(cells.get(0).text.toString());
        String loanerCell = cells.get(1).text.toString();
        if (ship.isEmpty()) {
          return reshaped(LoanerMatrixReshape.ROW_SHAPE);
        }
        if (ship.length() > MAX_TEXT_LENGTH || plain(loanerCell).length() > MAX_TEXT_LENGTH) {
          return reshaped(LoanerMatrixReshape.CELL_TOO_LONG);
        }
        parsed.add(
            new LoanerMatrixRowText(
                ship, loaners(loanerCell), cells.get(0).marked || cells.get(1).marked));
      }
      return new LoanerMatrixParse.Parsed(stamp, parsed);
    }

    private static boolean isHeader(@NotNull List<Cell> cells) {
      return cells.size() == 2
          && SHIP_HEADER.equalsIgnoreCase(plain(cells.get(0).text.toString()))
          && LOANER_HEADER.equalsIgnoreCase(plain(cells.get(1).text.toString()));
    }

    private static @NotNull List<String> loaners(@NotNull String cellText) {
      List<String> items = new ArrayList<>();
      for (String item : LOANER_SEPARATOR.split(cellText, -1)) {
        String text = plain(item);
        if (!text.isEmpty()) {
          items.add(text);
        }
      }
      return items;
    }

    private static @NotNull LoanerMatrixParse reshaped(@NotNull LoanerMatrixReshape reason) {
      return new LoanerMatrixParse.Reshaped(reason);
    }
  }
}
