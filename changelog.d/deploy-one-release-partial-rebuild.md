### Fixed

- **Deploy und Promotion: ein `main`-Stand, der nur einen Teil der Images neu gebaut hat, lässt sich
  wieder ausrollen.** Die Ein-Release-Prüfung von `deploy.sh`, `promote.yml` und `promote-testing.yml`
  erkennt ein unverändert übernommenes Image an der Signatur seines `release-images`-Laufs statt an
  seinem Revisions-Label; eine abgebrochene Promotion fällt weiterhin auf. `promote-testing.yml`
  prüft das jetzt auch vor dem Verschieben von `:testing`.
