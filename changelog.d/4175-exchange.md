### Added
- **Trade routes: flights.** The server holds the route a member flies: position, traded quantities and
  prices, marks and edit steps are the same on every device, a deviating quantity re-plans the rest,
  and ended flights stay in the member's history for 90 days. The flight names the device of its last
  change, and a start or a step that lands late or twice does nothing more. New settings
  `traderoute.flight.*`.
- **Trade routes: storing a flown route.** The flown route can replace the saved or unit route it came
  from or become a new one. What is stored is a plan at today's prices, never what was really bought.
- **Trade routes: mission flights.** The crews of a mission route's fleet fly it as one flight, every
  reader of the mission can watch it, and the mission's managers can end it or write it back. It ends
  with the mission.
- **Exchange API: trade routes for connected applications.** An approved client can compute trade
  routes for the member as the route tool does, under scope `exchange.traderoutes.plan`. The routes
  answer only while the route tool is switched on, and no client holds the scopes yet.
- **Exchange API: saved trade routes.** A connected application can read the member's saved trade
  routes and, with `exchange.traderoutes.write`, save, rename, replace and delete them. A route with
  a hangar ship or a stored loadout the application may not read is only listed, without its figures.
- **Exchange API: opening and editing trade routes.** A connected application can open a saved
  route or a shared one by its code, re-plan and optimise a computed route, and ask for further stops
  and more cargo.
- **Exchange API: stop ratings.** A connected application can read what members report about stops
  and, with `exchange.stopratings.write`, report and delete the member's own ratings.
- **Trade routes: ratings need several members.** A combined rating of a stop shows only once three
  members reported it, how the reports spread only once five did, and both go again when members
  withdraw. That holds for admins too, and an admin's reset names the number of reports only from
  three members on.
- **Privacy policy: trade routes, stop ratings and flights.** The policy names what the route tool
  stores, who sees it and when it is deleted.
- **Exchange API: flying a trade route.** With `exchange.traderoutes.fly` a connected application can
  start, tick, mark, edit and end the route the member flies, and read their flight history. It is the
  same flight as on the website, and a running one is never replaced.
