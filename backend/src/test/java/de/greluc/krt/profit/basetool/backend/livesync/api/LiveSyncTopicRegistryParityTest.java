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

package de.greluc.krt.profit.basetool.backend.livesync.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Build gate that keeps the backend's live-sync topic registry a subset of the frontend's
 * (ADR-0274), by parsing the frontend's source. Reads only the first three constructor arguments of
 * each enum constant.
 *
 * <p>The backend publishes into these rooms and never listens on them, so a prefix or section key
 * only this side knows is a frame the browser clips away on arrival: the page simply stays old,
 * with nothing broken and nothing logged.
 */
class LiveSyncTopicRegistryParityTest {

  /** Path of the frontend registry, relative to the repository root. */
  private static final String FRONTEND_REGISTRY =
      "frontend/src/main/java/de/greluc/krt/profit/basetool/frontend/kernel/livesync/LiveSyncTopicClass.java";

  /** An enum constant's name and the start of its argument list. */
  private static final Pattern CONSTANT = Pattern.compile("(?m)^ {2}([A-Z][A-Z0-9_]*)\\s*\\(");

  /** The first string literal in an argument list — the wire prefix. */
  private static final Pattern FIRST_STRING = Pattern.compile("\"([^\"]*)\"");

  /** The first boolean in an argument list — whether the class is per-resource. */
  private static final Pattern FIRST_BOOLEAN = Pattern.compile("\\b(true|false)\\b");

  /** The section whitelist. Its literals never contain a parenthesis, so this stays non-greedy. */
  private static final Pattern SECTIONS = Pattern.compile("Set\\.of\\(([^)]*)\\)");

  private static final Pattern STRING_LITERAL = Pattern.compile("\"([^\"]*)\"");

  @Test
  @DisplayName("every backend topic class exists in the frontend with the same arity")
  void everyBackendClassExistsInTheFrontend() throws IOException {
    Map<String, FrontendClass> frontend = parseFrontendRegistry();

    for (LiveSyncTopicClass backendClass : LiveSyncTopicClass.values()) {
      String key = key(backendClass.prefix(), backendClass.perResource());
      assertThat(frontend)
          .as(
              "backend class %s (prefix '%s', per-resource %s) must exist in the frontend"
                  + " registry — the backend publishes onto the frontend's channel, so a room only"
                  + " this side knows is a room whose frames nobody receives",
              backendClass, backendClass.prefix(), backendClass.perResource())
          .containsKey(key);
    }
  }

  @Test
  @DisplayName("every backend section is a section the frontend also names")
  void everyBackendSectionExistsInTheFrontend() throws IOException {
    Map<String, FrontendClass> frontend = parseFrontendRegistry();

    for (LiveSyncTopicClass backendClass : LiveSyncTopicClass.values()) {
      FrontendClass peer = frontend.get(key(backendClass.prefix(), backendClass.perResource()));
      if (peer == null) {
        continue;
      }
      assertThat(peer.sections())
          .as(
              "sections of backend class %s must all exist in the frontend's %s — a key only this"
                  + " side knows is clipped away on arrival there, so the page never refreshes that"
                  + " region after an exchange or ingest write",
              backendClass, peer.name())
          .containsAll(backendClass.allowedSections());
    }
  }

  @Test
  @DisplayName("the registry holds only rooms the backend actually publishes into")
  void onlyRoomsTheBackendPublishesIntoAreDeclared() throws IOException {
    Map<String, FrontendClass> frontend = parseFrontendRegistry();
    assertThat(frontend).containsKey(key("bank", false));

    Set<String> backendKeys = new LinkedHashSet<>();
    for (LiveSyncTopicClass backendClass : LiveSyncTopicClass.values()) {
      backendKeys.add(key(backendClass.prefix(), backendClass.perResource()));
    }
    assertThat(backendKeys)
        .as(
            "a room the backend never publishes into is a room this registry should not name; the"
                + " backend also publishes committed catalogue reference changes (ADR-0274), bank"
                + " requests written through the exchange (REQ-XCH-030), the accounts a"
                + " currency wipe booked on (REQ-PATCH-046), the crew board of a mission whose"
                + " unit a ship left (REQ-HANGAR-006), the finance section of a mission whose"
                + " earmarked stock a patch change wiped (REQ-PATCH-013) and the missions of an"
                + " operation one of which changed its routes (REQ-TRADE-185)")
        .contains(
            key("order", true),
            key("bank", false),
            key("bank", true),
            key("orgunit-bank", false),
            key("refinery", false),
            key("refinery-order", true),
            key("orders", false),
            key("mission", true),
            key("operation", true))
        .doesNotContain(
            key("members", false),
            key("missions", false),
            key("org-structure", false),
            key("exchange-clients", false));
  }

  /**
   * Reads and parses the frontend registry.
   *
   * @return each frontend class by prefix and arity
   * @throws IOException if the source cannot be read
   */
  private static Map<String, FrontendClass> parseFrontendRegistry() throws IOException {
    Path source = repositoryRoot().resolve(FRONTEND_REGISTRY);
    if (!Files.isRegularFile(source)) {
      return fail(
          "Frontend live-sync registry not found at %s. It is the other half of this bridge; if it"
              + " moved, move this gate with it rather than deleting it.",
          source);
    }
    String text = stripComments(Files.readString(source, StandardCharsets.UTF_8));
    String constants = text.substring(text.indexOf('{') + 1);

    Map<String, FrontendClass> parsed = new LinkedHashMap<>();
    Matcher constant = CONSTANT.matcher(constants);
    while (constant.find()) {
      String name = constant.group(1);
      String args = argumentList(constants, constant.end() - 1);
      if (args == null) {
        continue;
      }
      Matcher prefix = FIRST_STRING.matcher(args);
      Matcher perResource = FIRST_BOOLEAN.matcher(args);
      Matcher sections = SECTIONS.matcher(args);
      if (!prefix.find() || !perResource.find() || !sections.find()) {
        continue;
      }
      parsed.put(
          key(prefix.group(1), Boolean.parseBoolean(perResource.group(1))),
          new FrontendClass(name, literals(sections.group(1))));
    }
    assertThat(parsed)
        .as("the frontend registry parsed to nothing — the parse, not the registry, is broken")
        .isNotEmpty();
    return parsed;
  }

  /**
   * Extracts the balanced argument list starting at an opening parenthesis.
   *
   * @param text the enum body
   * @param open index of the {@code (}
   * @return the text between the parentheses, or {@code null} if they never balance
   */
  private static String argumentList(String text, int open) {
    int depth = 0;
    for (int i = open; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '(') {
        depth++;
      } else if (c == ')') {
        depth--;
        if (depth == 0) {
          return text.substring(open + 1, i);
        }
      }
    }
    return null;
  }

  /**
   * Pulls the string literals out of a {@code Set.of(...)} argument.
   *
   * @param raw the text between the parentheses
   * @return the literal values
   */
  private static Set<String> literals(String raw) {
    Set<String> values = new LinkedHashSet<>();
    Matcher literal = STRING_LITERAL.matcher(raw);
    while (literal.find()) {
      values.add(literal.group(1));
    }
    return values;
  }

  /**
   * Removes block and line comments so a prefix or a section mentioned in prose cannot be parsed as
   * a declaration.
   *
   * @param source the Java source
   * @return the source with comments blanked
   */
  private static String stripComments(String source) {
    return source.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
  }

  /**
   * Walks up from the working directory to the repository root.
   *
   * @return the directory holding both modules
   */
  private static Path repositoryRoot() {
    Path candidate = Paths.get("").toAbsolutePath();
    while (candidate != null) {
      if (Files.isDirectory(candidate.resolve("frontend/src/main/java"))
          && Files.isDirectory(candidate.resolve("backend/src/main/java"))) {
        return candidate;
      }
      candidate = candidate.getParent();
    }
    return fail("Could not locate the repository root from %s", Paths.get("").toAbsolutePath());
  }

  /**
   * Builds the lookup key, which is prefix plus arity because prefix alone collides.
   *
   * @param prefix the wire prefix
   * @param perResource whether the class names a resource
   * @return the key
   */
  private static String key(String prefix, boolean perResource) {
    return prefix + (perResource ? ":{id}" : "");
  }

  /**
   * One parsed frontend enum constant.
   *
   * @param name the constant's name, used only in failure messages
   * @param sections its section whitelist
   */
  private record FrontendClass(String name, Set<String> sections) {}
}
