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

package de.greluc.krt.profit.basetool.frontend.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.frontend.architecture.RepositoryPaths;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Every write an application can make has a name in the member's list of recent changes
 * (REQ-XCH-032). The actions are read from the backend's source file, since the frontend holds no
 * backend classes.
 */
class ExchangeActivityActionMessageCoverageTest {

  private static final Pattern CONSTANT =
      Pattern.compile("(?m)^ {2}([A-Z][A-Z_]+)\\(ExchangeResource\\.");

  /**
   * No action falls back to its raw code.
   *
   * @param language the bundle's language
   * @throws IOException when a file cannot be read
   */
  @ParameterizedTest
  @ValueSource(strings = {"de", "en"})
  void everyActionHasALabel(String language) throws IOException {
    Properties messages = new Properties();
    try (Reader reader =
        Files.newBufferedReader(
            RepositoryPaths.resolve(
                "frontend/src/main/resources/messages_" + language + ".properties"))) {
      messages.load(reader);
    }
    List<String> actions = actions();

    assertThat(actions).hasSizeGreaterThan(30).contains("ORG_STOCK_BOOK_IN");
    assertThat(actions)
        .filteredOn(action -> {
          String label = messages.getProperty("connectedApps.activity.action." + action);
          return label == null || label.isBlank();
        })
        .isEmpty();
  }

  private static List<String> actions() throws IOException {
    String source =
        Files.readString(
            RepositoryPaths.resolve(
                "backend/src/main/java/de/greluc/krt/profit/basetool/backend/exchange/internal/"
                    + "ExchangeJournalAction.java"));
    return CONSTANT.matcher(source).results().map(match -> match.group(1)).toList();
  }
}
