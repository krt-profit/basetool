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

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Splits an article body into start tags, end tags and entity-decoded text for {@link
 * LoanerMatrixParser}; markup is never rendered or kept.
 *
 * <p>Comments, doctype and processing instructions are skipped, and so is the content of {@code
 * script}, {@code style}, {@code textarea}, {@code title} and {@code noscript}.
 */
final class LoanerArticleHtml {

  /** Elements whose content is raw text, skipped as a whole. */
  private static final Set<String> RAW_TEXT_ELEMENTS =
      Set.of("script", "style", "textarea", "title", "noscript");

  /** The named character references the decoder knows; any other one stays literal. */
  private static final Map<String, String> NAMED_ENTITIES =
      Map.ofEntries(
          Map.entry("amp", "&"),
          Map.entry("lt", "<"),
          Map.entry("gt", ">"),
          Map.entry("quot", "\""),
          Map.entry("apos", "'"),
          Map.entry("nbsp", "\u00A0"),
          Map.entry("ndash", "–"),
          Map.entry("mdash", "—"),
          Map.entry("lsquo", "‘"),
          Map.entry("rsquo", "’"),
          Map.entry("ldquo", "“"),
          Map.entry("rdquo", "”"),
          Map.entry("hellip", "…"),
          Map.entry("bull", "•"),
          Map.entry("middot", "·"),
          Map.entry("times", "×"));

  /** Most digits a numeric character reference may carry before it stays literal. */
  private static final int MAX_REFERENCE_DIGITS = 8;

  /** The code point a numeric reference to no valid character decodes to. */
  private static final int REPLACEMENT_CHARACTER = 0xFFFD;

  private LoanerArticleHtml() {}

  /** Receives the parts of a scanned body in document order. */
  interface Handler {

    /**
     * Receives a start tag.
     *
     * @param name the element name in lower case
     * @param attributes the attributes by lower-case name, values entity-decoded
     */
    void startTag(@NotNull String name, @NotNull Map<String, String> attributes);

    /**
     * Receives an end tag.
     *
     * @param name the element name in lower case
     */
    void endTag(@NotNull String name);

    /**
     * Receives a run of text between two tags.
     *
     * @param text the entity-decoded text, never empty
     */
    void text(@NotNull String text);
  }

  /**
   * Scans the whole body and hands its parts to the handler.
   *
   * @param html the body
   * @param handler the receiver of tags and text
   */
  static void scan(@NotNull String html, @NotNull Handler handler) {
    int position = 0;
    while (position < html.length()) {
      int open = html.indexOf('<', position);
      if (open < 0) {
        emitText(html.substring(position), handler);
        return;
      }
      if (open > position) {
        emitText(html.substring(position, open), handler);
      }
      position = markup(html, open, handler);
    }
  }

  /**
   * Reads the markup starting at a {@code <} and returns where the text after it starts.
   *
   * @param html the body
   * @param open the index of the {@code <}
   * @param handler the receiver of tags and text
   * @return the index after the markup
   */
  private static int markup(@NotNull String html, int open, @NotNull Handler handler) {
    if (html.startsWith("<!--", open)) {
      int close = html.indexOf("-->", open + 4);
      return close < 0 ? html.length() : close + 3;
    }
    if (open + 1 >= html.length()) {
      handler.text("<");
      return html.length();
    }
    char next = html.charAt(open + 1);
    if (next == '/') {
      return endTag(html, open + 2, handler);
    }
    if (next == '!' || next == '?') {
      return afterClosingBracket(html, open + 2);
    }
    if (isAsciiLetter(next)) {
      return startTag(html, open + 1, handler);
    }
    handler.text("<");
    return open + 1;
  }

  private static int endTag(@NotNull String html, int nameStart, @NotNull Handler handler) {
    if (nameStart >= html.length() || !isAsciiLetter(html.charAt(nameStart))) {
      return afterClosingBracket(html, nameStart);
    }
    int nameEnd = nameEnd(html, nameStart);
    handler.endTag(html.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT));
    return afterClosingBracket(html, nameEnd);
  }

  private static int startTag(@NotNull String html, int nameStart, @NotNull Handler handler) {
    int nameEnd = nameEnd(html, nameStart);
    String name = html.substring(nameStart, nameEnd).toLowerCase(Locale.ROOT);
    Map<String, String> attributes = new HashMap<>();
    int position = nameEnd;
    boolean selfClosing = false;
    while (position < html.length()) {
      char current = html.charAt(position);
      if (current == '>') {
        position++;
        break;
      }
      if (Character.isWhitespace(current)) {
        position++;
        continue;
      }
      if (current == '/' || current == '=') {
        selfClosing = current == '/';
        position++;
        continue;
      }
      selfClosing = false;
      position = attribute(html, position, attributes);
    }
    handler.startTag(name, Map.copyOf(attributes));
    if (selfClosing || !RAW_TEXT_ELEMENTS.contains(name)) {
      return position;
    }
    int close = indexOfIgnoreCase(html, "</" + name, position);
    if (close < 0) {
      return html.length();
    }
    handler.endTag(name);
    return afterClosingBracket(html, close + 2 + name.length());
  }

  /**
   * Reads one attribute and stores the first value of each name.
   *
   * @param html the body
   * @param start the index of the attribute name's first character, which ends no name
   * @param attributes the attributes read so far
   * @return the index after the attribute
   */
  private static int attribute(
      @NotNull String html, int start, @NotNull Map<String, String> attributes) {
    int position = start + 1;
    while (position < html.length() && !endsAttributeName(html.charAt(position))) {
      position++;
    }
    String name = html.substring(start, position).toLowerCase(Locale.ROOT);
    position = skipWhitespace(html, position);
    String value = "";
    if (position < html.length() && html.charAt(position) == '=') {
      position = skipWhitespace(html, position + 1);
      int valueStart = position;
      if (position < html.length()
          && (html.charAt(position) == '"' || html.charAt(position) == '\'')) {
        char quote = html.charAt(position);
        int close = html.indexOf(quote, position + 1);
        int valueEnd = close < 0 ? html.length() : close;
        value = html.substring(position + 1, valueEnd);
        position = close < 0 ? html.length() : close + 1;
      } else {
        while (position < html.length()
            && !Character.isWhitespace(html.charAt(position))
            && html.charAt(position) != '>') {
          position++;
        }
        value = html.substring(valueStart, position);
      }
    }
    attributes.putIfAbsent(name, decode(value));
    return position;
  }

  private static boolean endsAttributeName(char character) {
    return Character.isWhitespace(character)
        || character == '='
        || character == '>'
        || character == '/';
  }

  private static int skipWhitespace(@NotNull String html, int start) {
    int position = start;
    while (position < html.length() && Character.isWhitespace(html.charAt(position))) {
      position++;
    }
    return position;
  }

  private static int nameEnd(@NotNull String html, int start) {
    int position = start;
    while (position < html.length() && isAsciiLetterOrDigit(html.charAt(position))) {
      position++;
    }
    return position;
  }

  private static int indexOfIgnoreCase(@NotNull String html, @NotNull String needle, int from) {
    for (int position = from; position + needle.length() <= html.length(); position++) {
      if (html.regionMatches(true, position, needle, 0, needle.length())) {
        return position;
      }
    }
    return -1;
  }

  private static int afterClosingBracket(@NotNull String html, int start) {
    int close = html.indexOf('>', start);
    return close < 0 ? html.length() : close + 1;
  }

  private static void emitText(@NotNull String raw, @NotNull Handler handler) {
    if (!raw.isEmpty()) {
      handler.text(decode(raw));
    }
  }

  /**
   * Decodes the character references of a text; a reference without its {@code ;}, an unknown name
   * and an over-long number stay literal.
   *
   * @param raw the text as written
   * @return the decoded text
   */
  static @NotNull String decode(@NotNull String raw) {
    int amp = raw.indexOf('&');
    if (amp < 0) {
      return raw;
    }
    StringBuilder decoded = new StringBuilder(raw.length());
    int position = 0;
    while (amp >= 0) {
      decoded.append(raw, position, amp);
      int semicolon = raw.indexOf(';', amp + 1);
      String replacement = semicolon < 0 ? null : reference(raw.substring(amp + 1, semicolon));
      if (replacement == null) {
        decoded.append('&');
        position = amp + 1;
      } else {
        decoded.append(replacement);
        position = semicolon + 1;
      }
      amp = raw.indexOf('&', position);
    }
    decoded.append(raw, position, raw.length());
    return decoded.toString();
  }

  /**
   * Resolves the body of one character reference.
   *
   * @param body the text between {@code &} and {@code ;}
   * @return the character it names, or {@code null} when it names none the decoder knows
   */
  private static @Nullable String reference(@NotNull String body) {
    if (body.startsWith("#x") || body.startsWith("#X")) {
      return numeric(body.substring(2), 16);
    }
    if (body.startsWith("#")) {
      return numeric(body.substring(1), 10);
    }
    return NAMED_ENTITIES.get(body);
  }

  private static @Nullable String numeric(@NotNull String digits, int radix) {
    if (digits.isEmpty() || digits.length() > MAX_REFERENCE_DIGITS) {
      return null;
    }
    // Eight hex digits exceed an int, never a long.
    long codePoint = 0;
    for (int index = 0; index < digits.length(); index++) {
      int digit = Character.digit(digits.charAt(index), radix);
      if (digit < 0) {
        return null;
      }
      codePoint = codePoint * radix + digit;
    }
    boolean valid =
        codePoint > 0
            && codePoint <= Character.MAX_CODE_POINT
            && (codePoint < Character.MIN_SURROGATE || codePoint > Character.MAX_SURROGATE);
    return Character.toString(valid ? Math.toIntExact(codePoint) : REPLACEMENT_CHARACTER);
  }

  private static boolean isAsciiLetter(char character) {
    return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z');
  }

  private static boolean isAsciiLetterOrDigit(char character) {
    return isAsciiLetter(character) || (character >= '0' && character <= '9');
  }
}
