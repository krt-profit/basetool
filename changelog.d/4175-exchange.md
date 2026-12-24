### Added
- **Exchange API: trade routes for connected applications.** An approved client can compute trade
  routes for the member as the route tool does, under scope `exchange.traderoutes.plan`. The routes
  answer only while the route tool is switched on, and no client holds the scopes yet.
- **Exchange API: saved trade routes.** A connected application can read the member's saved trade
  routes and, with `exchange.traderoutes.write`, save, rename, replace and delete them. A route that
  counts with one of the member's stored loadouts stays closed to it.
