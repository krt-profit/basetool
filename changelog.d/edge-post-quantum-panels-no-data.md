### Fixed

- **Monitoring / Edge-Dashboard.** Die Panels zum Post-Quantum-Anteil und zu den
  Key-Exchange-Gruppen zeigen wieder Daten, und der Alarm `EdgePostQuantumKeyExchangeAbsent` kann
  wieder auslösen: Alloy schneidet den Zeilenumbruch ab, den das Journal an jede Container-Zeile
  hängt. Das Panel „Edge error-line rate" zählt nur noch Zeilen aus dem Fehler-Log der Edge statt
  aller Edge-Zeilen.
