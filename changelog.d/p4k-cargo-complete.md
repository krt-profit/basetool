### Fixed

- **P4K-Import.** Die Frachtkapazität eines Schiffs übernimmt der Import nur noch, wenn p4kx sie als
  vollständig ausweist (`cargo.scuComplete`), nicht schon, wenn kein Frachtgitter unlesbar ist. Bei
  Fahrzeugen wie Cyclone, Nox, Centurion und Spartan bleibt damit der gespeicherte Wert; eine
  Abweichung erscheint im Sync-Bericht.
