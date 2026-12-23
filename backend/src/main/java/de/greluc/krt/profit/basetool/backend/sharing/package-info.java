/**
 * The sharing module: the share codes of every kind of share, their lookup and its budget
 * (REQ-TRADE-088, REQ-TRADE-090, ADR-0494). It knows a target by kind and id only.
 */
@ApplicationModule(
    allowedDependencies = {
      "audit::api",
      "catalogue::api",
      "identity::api",
      "kernel",
      "livesync::api",
      "notification::api",
      "platform::api",
      "travel::api"
    })
package de.greluc.krt.profit.basetool.backend.sharing;

import org.springframework.modulith.ApplicationModule;
