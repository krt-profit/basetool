### Fixed

- **P4K-Import.** Item-Werte, Feuermodi, Item-Fakten, Standardmontagen und Anschlüsse entfernt der
  Import erst nach Bestätigung, wenn mehr als 5 % einer Werteliste wegfallen; Vorschau und Bericht
  zeigen das wie bei den übrigen Wertelisten.
- **P4K-Import.** Hat der Import Einträge zurückgehalten, weil mehr als 5 % wegfallen würden, bleibt
  es beim erneuten Anwenden derselben Datei dabei. Bisher zählten die inzwischen neu angelegten
  Einträge mit, und der zweite Lauf konnte ohne Bestätigung entfernen. Das endet erst mit der
  Bestätigung oder mit einem Import, der alle Einträge beurteilen konnte; Bericht und Dialog zeigen
  es an. Die Bestätigung gilt nur für das, was die Vorschau genannt hat, nur bis zu der gezeigten
  Anzahl und nur, solange seit dieser Vorschau kein Import angewendet wurde.
- **Spielkatalog.** Ein Wert, den der aktuelle Export nicht bestätigt, gilt nicht mehr als
  unverschlüsselt belegt und fehlt im öffentlichen Katalog, bis ein Import ihn wieder bestätigt.
