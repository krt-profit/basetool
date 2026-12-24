/**
 * The loadout module: the loadouts members keep for the ships of their hangar (REQ-LOADOUT-025,
 * ADR-0490, rank 8).
 */
@ApplicationModule(
    allowedDependencies = {
      "admin::api",
      "audit::api",
      "blueprint::api",
      "catalogue::api",
      "hangar::api",
      "identity::api",
      "kernel",
      "livesync::api",
      "notification::api",
      "orgunit::api",
      "platform::api",
      "reputation::api",
      "scope::api",
      "sharing::api",
      "starmap::api",
      "travel::api"
    })
package de.greluc.krt.profit.basetool.backend.loadout;

import org.springframework.modulith.ApplicationModule;
