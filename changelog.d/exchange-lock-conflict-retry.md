### Fixed

- **Verbundene Anwendungen.** Scheitert ein Schreibvorgang einer Anwendung daran, dass gerade ein
  anderer dieselben Einträge hält, etwa dieselben Raffinerieaufträge, oder an der Umzugssperre eines
  Patchwechsels, kommt ihre Wiederholung jetzt wirklich beim Basetool an. Bisher bekam die
  Anwendung eine Stunde lang dieselbe Ablehnung zurück.
