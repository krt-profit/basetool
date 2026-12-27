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

package de.greluc.krt.profit.basetool.backend.loadout.internal;

import de.greluc.krt.profit.basetool.backend.identity.api.User;
import de.greluc.krt.profit.basetool.backend.support.HangarFixtures;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.ApplicationContext;

/** A shared loadout "Escort" and members who may report it. */
record ReportableShare(
    @NotNull ApplicationContext context,
    @NotNull UUID loadout,
    @NotNull User owner,
    @NotNull String code,
    @NotNull HangarFixtures members) {

  /**
   * Shares a new loadout of a new member.
   *
   * @param context the application's context
   * @return the share
   */
  static @NotNull ReportableShare of(@NotNull ApplicationContext context) {
    SharableLoadout loadout = SharableLoadout.of(context);
    String code =
        context
            .getBean(LoadoutShareService.class)
            .share(loadout.owner().getId(), loadout.id())
            .code();
    return new ReportableShare(
        context,
        loadout.id(),
        loadout.owner(),
        code,
        HangarFixtures.of(context).withTag("Reporter" + UUID.randomUUID()));
  }

  /**
   * Creates a member who may report.
   *
   * @param name the member's name
   * @return the member
   */
  @NotNull
  User member(@NotNull String name) {
    return members.user(name);
  }

  /**
   * Reports the share.
   *
   * @param reporter the reporting member
   * @param text the sentence, or {@code null}
   */
  void report(@NotNull User reporter, @Nullable String text) {
    context
        .getBean(LoadoutShareReportService.class)
        .report(reporter.getId(), new LoadoutShareReportRequest(code, text));
  }
}
