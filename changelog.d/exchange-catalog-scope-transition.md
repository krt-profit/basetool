### Deprecated

- **Verbundene Anwendungen: Katalog-Scopes für Auflösung und Lagerorte.** `catalog/locations`
  verlangt `exchange.catalog.starmap.read`, `catalog/resolve` den Lese-Scope der Katalogdomäne
  seiner `kind`. Bis zum Ende der Übergangsfrist (`BASETOOL_EXCHANGE_SCOPE_TRANSITION_END`,
  Standard 90 Tage) reicht weiter jeder Exchange-Scope; jede solche Nutzung wird je Client gezählt
  und im Service-Dokument als Deprecation mit Enddatum angekündigt, danach folgt
  `403 SCOPE_MISSING`.
