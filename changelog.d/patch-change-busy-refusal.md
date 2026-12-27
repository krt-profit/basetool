### Fixed

- Meldet eine verbundene Anwendung Schiffe oder Lagerbestand, während gerade ein Patchwechsel
  eingetragen wird, bekommt sie eine klare Absage (`PESSIMISTIC_LOCK`) und kann dieselbe Anfrage
  gleich wiederholen. Bisher kam ein Serverfehler, der offen ließ, ob etwas gespeichert wurde.
