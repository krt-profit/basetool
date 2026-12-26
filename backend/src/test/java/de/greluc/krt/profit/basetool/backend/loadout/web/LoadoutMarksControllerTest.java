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

package de.greluc.krt.profit.basetool.backend.loadout.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.greluc.krt.profit.basetool.backend.kernel.Roles;
import de.greluc.krt.profit.basetool.backend.loadout.internal.LoadoutMarksService;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

/** The marks are asked for a bounded number of ships (REQ-LOADOUT-026). */
@SpringBootTest
@Transactional
class LoadoutMarksControllerTest {

  @Autowired private WebApplicationContext context;

  private MockMvc mockMvc;
  private UUID caller;

  @BeforeEach
  void seed() {
    mockMvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    caller = HangarFixtures.of(context).withTag("Marks").user("caller").getId();
  }

  @Test
  void aPageOfShips_andNone_areAnswered_andTooManyAreRefused() throws Exception {
    assertThat(LoadoutMarksService.MAX_SHIPS).isPositive();

    ask(LoadoutMarksService.MAX_SHIPS)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value(0))
        .andExpect(jsonPath("$.ships", hasSize(0)));
    ask(0).andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));
    ask(LoadoutMarksService.MAX_SHIPS + 1).andExpect(status().isBadRequest());
  }

  private ResultActions ask(int ships) throws Exception {
    String[] ids =
        IntStream.range(0, ships)
            .mapToObj(_ -> UUID.randomUUID().toString())
            .toArray(String[]::new);
    return mockMvc.perform(
        get("/api/v1/loadouts/marks")
            .param("ships", ids.length == 0 ? new String[] {""} : ids)
            .with(
                jwt()
                    .jwt(token -> token.subject(caller.toString()))
                    .authorities(new SimpleGrantedAuthority("ROLE_" + Roles.KRT_MEMBER))));
  }
}
