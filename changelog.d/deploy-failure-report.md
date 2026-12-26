### Changed

- **Deploy-Fehlermeldungen treffen genauer.** Lässt sich das Keycloak-Image einer Version einmal nicht
  abfragen, wartet `deploy.sh` und meldet erst nach 15 Minuten einen Fehler. Die Meldung endet von selbst,
  sobald die laufende Version wieder in Ordnung ist; der Fehler einer anderen Version bleibt gemeldet.
  `deploy.sh --reapply` endet mit einem Fehler, wenn gerade ein anderer Lauf aktiv ist.
