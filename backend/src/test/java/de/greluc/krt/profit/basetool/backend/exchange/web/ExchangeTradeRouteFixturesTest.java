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

package de.greluc.krt.profit.basetool.backend.exchange.web;

import static de.greluc.krt.profit.basetool.backend.exchange.web.ExchangeTradeRouteWorld.json;
import static org.assertj.core.api.Assertions.assertThat;

import de.greluc.krt.profit.basetool.backend.exchange.internal.ExchangeCapability;
import de.greluc.krt.profit.basetool.backend.support.CommittedRows;
import de.greluc.krt.profit.basetool.testsupport.exchange.ExchangeSeam;
import de.greluc.krt.profit.basetool.testsupport.exchange.RelayOperation;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;

/**
 * Sends every published request example of the trade-route family to the backend. The examples name
 * rows nobody committed, so an answer is a refusal by the family's own code or an unknown row; one
 * by the validation means that the backend reads the body in another way than its schema.
 */
@SpringBootTest
class ExchangeTradeRouteFixturesTest {

  private static final Path EXAMPLES = Path.of("../docs/exchange/examples/v1");
  private static final String FAMILY = "/trade-routes";
  private static final String FAMILY_CODE = "TRADE_ROUTE_";
  private static final String UNKNOWN_ROW = "NOT_FOUND";

  @Autowired private WebApplicationContext context;
  @RegisterExtension private final CommittedRows committed = new CommittedRows();

  private ExchangeTradeRouteWorld world;

  @BeforeEach
  void setUp() {
    world = new ExchangeTradeRouteWorld(context, committed);
  }

  @AfterEach
  void tearDown() {
    world.close();
  }

  @Test
  void everyPublishedRequestIsReadAsItsSchemaDescribesIt() throws Exception {
    String capabilities =
        Arrays.stream(ExchangeCapability.values())
            .map(ExchangeCapability::getScope)
            .collect(Collectors.joining(","));
    Set<String> folders = new HashSet<>();
    List<String> misread = new ArrayList<>();
    for (RelayOperation operation : ExchangeSeam.OPERATIONS) {
      String schema = operation.requestSchema();
      if (!operation.relayPath().startsWith(FAMILY + "/") || schema == null) {
        continue;
      }
      String folder = schema.replace(".schema.json", "").replace("#/$defs/", "--");
      List<Path> examples = examplesIn(folder);
      assertThat(examples).as(folder).isNotEmpty();
      String path =
          operation
              .relayPath()
              .substring(FAMILY.length())
              .replace("{id}", UUID.randomUUID().toString());
      for (Path example : examples) {
        MockHttpServletResponse answer =
            world.send(path, Files.readString(example, StandardCharsets.UTF_8), capabilities);
        String code = json(answer).path("code").asString(FAMILY_CODE);
        if (!code.startsWith(FAMILY_CODE) && !UNKNOWN_ROW.equals(code)) {
          misread.add(path + " " + example.getFileName() + ": " + answer.getContentAsString());
        }
      }
      folders.add(folder);
    }
    assertThat(misread).isEmpty();
    assertThat(folders).hasSizeGreaterThanOrEqualTo(12);
  }

  @NotNull
  private static List<Path> examplesIn(@NotNull String folder) throws IOException {
    try (Stream<Path> files = Files.list(EXAMPLES.resolve(folder).resolve("valid"))) {
      return files.sorted().toList();
    }
  }
}
