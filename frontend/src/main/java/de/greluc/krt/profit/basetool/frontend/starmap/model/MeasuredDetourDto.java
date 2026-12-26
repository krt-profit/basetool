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

package de.greluc.krt.profit.basetool.frontend.starmap.model;

import de.greluc.krt.profit.basetool.frontend.kernel.model.BackendEnumAsString;
import de.greluc.krt.profit.basetool.frontend.kernel.model.DtoMirror;
import java.util.List;

/**
 * Frontend mirror of the backend {@code MeasuredDetourDto}: how a way differs from the one without
 * a closed tunnel (REQ-MAP-005).
 *
 * @param closed the tunnels it leaves out
 * @param extraSeconds how much longer it takes, or {@code null} without a time
 * @param extraMetres how much longer it is in metres
 */
@DtoMirror
public record MeasuredDetourDto(List<LeftOut> closed, Double extraSeconds, double extraMetres) {

  /**
   * A tunnel the way leaves out.
   *
   * @param firstGateway the name of one gateway
   * @param secondGateway the name of the other
   * @param reason why it is closed
   */
  public record LeftOut(
      String firstGateway, String secondGateway, @BackendEnumAsString String reason) {}
}
