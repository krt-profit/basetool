### Fixed

- **Monitoring.** `ClientErrorSpike` zählt bei CSP-Verstößen nur noch die unseres eigenen Codes.
  Stylesheets und Trusted-Types-Policies, die eine Browser-Erweiterung ohne Quelldatei in die Seite
  einschleust, lösten den Alarm bisher schon über den Browser eines einzelnen Mitglieds aus.
