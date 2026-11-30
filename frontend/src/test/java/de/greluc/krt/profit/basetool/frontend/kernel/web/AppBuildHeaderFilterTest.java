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

package de.greluc.krt.profit.basetool.frontend.kernel.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import de.greluc.krt.profit.basetool.frontend.kernel.layout.AppBuildId;
import java.util.Optional;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.info.BuildProperties;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * Unit tests for {@link AppBuildHeaderFilter} (REQ-FE-042): every answer names the running build by
 * its opaque identifier, never by its version, and the request goes on unchanged.
 */
class AppBuildHeaderFilterTest {

  @Test
  void everyAnswerNamesTheBuildIdentifierAndTheRequestGoesOn() throws Exception {
    Properties props = new Properties();
    props.setProperty("version", "1.27.0");
    props.setProperty("time", "2026-11-30T09:18:52.217Z");
    BuildProperties build = new BuildProperties(props);
    AppBuildHeaderFilter filter = new AppBuildHeaderFilter(Optional.of(build));
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/favicon.ico");
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    filter.doFilter(request, response, chain);

    String header = response.getHeader(AppBuildHeaderFilter.HEADER);
    assertEquals(AppBuildId.of(build), header);
    assertNotEquals("1.27.0", header, "the header must not name the version");
    assertSame(request, chain.getRequest());
  }

  @Test
  void withoutBuildInfoTheAnswerNamesTheDevFallback() throws Exception {
    AppBuildHeaderFilter filter = new AppBuildHeaderFilter(Optional.empty());
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(
        new MockHttpServletRequest("GET", "/missions"), response, new MockFilterChain());

    assertEquals("dev", response.getHeader(AppBuildHeaderFilter.HEADER));
  }
}
