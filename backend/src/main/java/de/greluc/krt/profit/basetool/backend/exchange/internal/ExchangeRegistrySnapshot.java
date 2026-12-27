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

package de.greluc.krt.profit.basetool.backend.exchange.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

/**
 * The registry's content as the gateway sees it: the switches that are on, whether the route tool
 * is, and every client by client id (REQ-XCH-003, REQ-BXCH-006, REQ-OXCH-009, REQ-TXCH-001). Two
 * snapshots are equal exactly when they grant the same access.
 *
 * @param switchedOn the switches that are on; every other one is off
 * @param tradeRoutesEnabled whether the route tool is on, a switch the exchange only reads
 * @param clients every registry client by its Keycloak client id, sorted
 */
public record ExchangeRegistrySnapshot(
    @NotNull @Unmodifiable Set<ExchangeSwitch> switchedOn,
    boolean tradeRoutesEnabled,
    @NotNull @Unmodifiable SortedMap<String, Client> clients) {

  /**
   * Copies the switches and the client map so the snapshot cannot change under its reader.
   *
   * @param switchedOn the switches that are on
   * @param tradeRoutesEnabled whether the route tool is on
   * @param clients every registry client by its Keycloak client id
   */
  public ExchangeRegistrySnapshot {
    Set<ExchangeSwitch> on = EnumSet.noneOf(ExchangeSwitch.class);
    on.addAll(switchedOn);
    switchedOn = Collections.unmodifiableSet(on);
    clients = Collections.unmodifiableSortedMap(new TreeMap<>(clients));
  }

  /**
   * Builds the snapshot that grants nothing: every switch off, the clients kept.
   *
   * @param clients every registry client by its Keycloak client id
   * @return the switched-off snapshot
   */
  @NotNull
  public static ExchangeRegistrySnapshot switchedOff(@NotNull SortedMap<String, Client> clients) {
    return new ExchangeRegistrySnapshot(Set.of(), false, clients);
  }

  /**
   * Tells whether a switch is on.
   *
   * @param target the switch
   * @return {@code true} when it is on
   */
  @Contract(pure = true)
  public boolean isOn(@NotNull ExchangeSwitch target) {
    return switchedOn.contains(target);
  }

  /**
   * One client's entry.
   *
   * @param displayName the product name
   * @param status whether the client may use the exchange
   * @param capabilities the granted scopes, sorted
   * @param minClientVersion the oldest served release, or {@code null}
   * @param requestsPerMinute the per-minute limit override, or {@code null}
   * @param writesPerDay the daily write quota override, or {@code null}
   * @param catalogMemberRequestsPerMinute the catalogue requests per minute and member override, or
   *     {@code null}
   * @param catalogClientRequestsPerMinute the catalogue requests per minute over all members
   *     override, or {@code null}
   * @param catalogTransfersPerDay the catalogue transfers per day, member and domain override, or
   *     {@code null}
   */
  public record Client(
      @NotNull String displayName,
      @NotNull ExchangeClientStatus status,
      @NotNull @Unmodifiable List<String> capabilities,
      @Nullable String minClientVersion,
      @Nullable Integer requestsPerMinute,
      @Nullable Integer writesPerDay,
      @Nullable Integer catalogMemberRequestsPerMinute,
      @Nullable Integer catalogClientRequestsPerMinute,
      @Nullable Integer catalogTransfersPerDay) {

    /**
     * Sorts and copies the capabilities.
     *
     * @param displayName the product name
     * @param status whether the client may use the exchange
     * @param capabilities the granted scopes
     * @param minClientVersion the oldest served release, or {@code null}
     * @param requestsPerMinute the per-minute limit override, or {@code null}
     * @param writesPerDay the daily write quota override, or {@code null}
     * @param catalogMemberRequestsPerMinute the catalogue requests per minute and member override,
     *     or {@code null}
     * @param catalogClientRequestsPerMinute the catalogue requests per minute over all members
     *     override, or {@code null}
     * @param catalogTransfersPerDay the catalogue transfers per day, member and domain override, or
     *     {@code null}
     */
    public Client {
      capabilities = capabilities.stream().sorted().distinct().toList();
    }
  }

  /**
   * Builds a snapshot from the settings row and the registry rows; without a settings row every
   * switch counts as off.
   *
   * @param settings the switches, or {@code null} when the row is missing
   * @param tradeRoutesEnabled whether the route tool is on
   * @param rows the registry clients with their capabilities loaded
   * @return the snapshot
   */
  @NotNull
  public static ExchangeRegistrySnapshot of(
      @Nullable ExchangeSettings settings,
      boolean tradeRoutesEnabled,
      @NotNull Collection<ExchangeClient> rows) {
    SortedMap<String, Client> clients = new TreeMap<>();
    for (ExchangeClient row : rows) {
      clients.put(
          row.getClientId(),
          new Client(
              row.getDisplayName(),
              row.getStatus(),
              row.getCapabilities().stream().map(ExchangeCapability::getScope).toList(),
              row.getMinClientVersion(),
              row.getRequestsPerMinute(),
              row.getWritesPerDay(),
              row.getCatalogMemberRequestsPerMinute(),
              row.getCatalogClientRequestsPerMinute(),
              row.getCatalogTransfersPerDay()));
    }
    if (settings == null) {
      return switchedOff(clients);
    }
    Set<ExchangeSwitch> on = EnumSet.noneOf(ExchangeSwitch.class);
    for (ExchangeSwitch target : ExchangeSwitch.values()) {
      if (target.isOn(settings)) {
        on.add(target);
      }
    }
    return new ExchangeRegistrySnapshot(on, tradeRoutesEnabled, clients);
  }

  /**
   * Combines the state before a change with the state after it into the state that grants no more
   * than either: each switch, the route tool's too, is on only if it is on in both, a client absent
   * from either is left out, a client suspended in either is suspended and keeps only the
   * capabilities both grant. Every other field keeps its value from {@code before}.
   *
   * @param before the registry before the change
   * @param after the registry after the change
   * @return the most restrictive combination
   */
  @NotNull
  @Contract(pure = true)
  public static ExchangeRegistrySnapshot restrictiveMerge(
      @NotNull ExchangeRegistrySnapshot before, @NotNull ExchangeRegistrySnapshot after) {
    SortedMap<String, Client> merged = new TreeMap<>();
    for (Map.Entry<String, Client> entry : before.clients().entrySet()) {
      Client then = entry.getValue();
      Client now = after.clients().get(entry.getKey());
      if (now == null) {
        continue;
      }
      List<String> capabilities = new ArrayList<>(then.capabilities());
      capabilities.retainAll(now.capabilities());
      ExchangeClientStatus status =
          then.status() == ExchangeClientStatus.SUSPENDED
                  || now.status() == ExchangeClientStatus.SUSPENDED
              ? ExchangeClientStatus.SUSPENDED
              : ExchangeClientStatus.ACTIVE;
      merged.put(
          entry.getKey(),
          new Client(
              then.displayName(),
              status,
              capabilities,
              then.minClientVersion(),
              then.requestsPerMinute(),
              then.writesPerDay(),
              then.catalogMemberRequestsPerMinute(),
              then.catalogClientRequestsPerMinute(),
              then.catalogTransfersPerDay()));
    }
    Set<ExchangeSwitch> on = EnumSet.noneOf(ExchangeSwitch.class);
    on.addAll(before.switchedOn());
    on.retainAll(after.switchedOn());
    return new ExchangeRegistrySnapshot(
        on, before.tradeRoutesEnabled() && after.tradeRoutesEnabled(), merged);
  }

  /**
   * Tells whether going from {@code before} to {@code after} takes any access away.
   *
   * @param before the registry before the change
   * @param after the registry after the change
   * @return {@code true} for a switch-off, a suspension, a removed client or a removed capability
   */
  @Contract(pure = true)
  public static boolean restricts(
      @NotNull ExchangeRegistrySnapshot before, @NotNull ExchangeRegistrySnapshot after) {
    return !restrictiveMerge(before, after).equals(before);
  }
}
