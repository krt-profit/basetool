/**
 * The trade-route module: route requests, the engine that plans them and everything a route is kept
 * as (REQ-TRADE-032). Its engine core, {@code internal.engine}, knows no framework and gets its
 * data with every call.
 */
@ApplicationModule(
    allowedDependencies = {
      "admin::api",
      "audit::api",
      "blueprint::api",
      "catalogue::api",
      "hangar::api",
      "identity::api",
      "inventory::api",
      "kernel",
      "livesync::api",
      "loadout::api",
      "mission::api",
      "notification::api",
      "orgunit::api",
      "patchchange::api",
      "platform::api",
      "reputation::api",
      "scope::api",
      "sharing::api",
      "starmap::api",
      "travel::api"
    })
package de.greluc.krt.profit.basetool.backend.traderoute;

import org.springframework.modulith.ApplicationModule;
