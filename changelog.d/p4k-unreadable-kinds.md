### Fixed

- **P4K-Import.** Einen Wert, den p4kx nicht lesen konnte, behält der Import jetzt auch bei Aufträgen,
  Shops, Lackierungen, Fraktionen, Ruf, Blueprint-Pools, Ressourcentypen und Blueprints und nennt
  ihn in Vorschau und Bericht, ebenso bei Schiffswerten. Solange kein Import ihn bestätigt, fehlt er
  im öffentlichen Katalog.
- **P4K-Import.** Würde ein Import mehr als 5 % der gespeicherten Loadouts, Shop-Sortimente,
  Lackierungen je Schiff oder Schiffsvarianten entfernen, braucht das jetzt den Haken „Markierung
  trotzdem anwenden“, wie bei den Item-Werten. Vorschau und Bericht nennen die Zahl.
- **P4K-Import.** Hat ein Datensatz keine lesbare GUID oder keinen lesbaren Klassennamen,
  markiert der Import in dieser Art nichts mehr als entfernt. Items, Schiffe und Loadouts, die ein
  unvollständiger Export nicht nennt, fehlen im öffentlichen Katalog, bis ein Import sie wieder
  bestätigt.
- **P4K-Import.** Kann p4kx eine Zutat eines Blueprints nicht lesen, behält der Import das ganze
  Rezept und die Rückgabe beim Zerlegen und meldet beides, statt die Zutat wegzulassen. Liefert eine
  Korrektur den fehlenden Wert, übernimmt der Import das Rezept; fehlt noch ein weiterer, öffnet die
  Korrektur einen Prüffall. Ein so ergänztes Rezept steht nicht im öffentlichen Katalog.
- **P4K-Import.** Kennt der Import eine Zutaten-Art eines Rezepts noch nicht, behält er das
  gespeicherte Rezept und nennt den Blueprint im Bericht. Ein neuer Blueprint bleibt dann ohne Rezept.
- **P4K-Import.** Ein unbrauchbarer Wert in einer Liste, einem Loadout, den Item-Werten, der
  Versicherung eines Schiffs oder den RSI-Store-Daten, ein zu langer Text oder eine unbrauchbare Zahl
  bricht den Import nicht mehr ab und ersetzt nichts: Der gespeicherte Wert bleibt, und der Bericht
  nennt das Feld. Fehlt ein Feld tief in einem Wert ganz, gilt es weiter als leer.
- **P4K-Import.** Kann der Import einen Namen, eine Beschreibung oder ein Kürzel nicht lesen, nennt der
  Bericht auch das, bei Schiffen, Items und ihren Anschlüssen, Materialien, Herstellern und
  Himmelskörpern gleichermaßen.
  Bisher blieb der gespeicherte Text ohne Hinweis stehen.
- **P4K-Import.** Ist der Name eines neuen Datensatzes länger als erlaubt oder der eines neuen
  Schiffs, Items oder Herstellers unlesbar, legt der Import ihn nicht an und meldet ihn. Ein anderer
  zu langer Text fehlt dann nur in der neuen Zeile.
- **P4K-Import.** Hat ein Frachtgitter, seine Halterung am Schiff oder die Größe eines Containers
  einen unbrauchbaren Wert, bleiben die gespeicherten Frachtgitter und Containergrößen stehen, und der
  Bericht nennt das Feld. Bisher gingen Werte des Gitters ohne Hinweis verloren.
- **P4K-Import.** Ein Item, dessen Angabe zur Spielbarkeit der Import nicht lesen kann oder nicht kennt,
  wird nicht mehr ausgeblendet, sondern gemeldet. Ist die Itemliste des Shops unlesbar, der es
  verkauft, oder das Produkt des Blueprints, der es herstellt, bleibt es ebenfalls sichtbar.
- **P4K-Import.** Solange eine Zutat eines Blueprints oder der Rohstofftyp eines Materials unlesbar ist,
  löscht und blendet der Import keine Materialien mehr aus, die davon abhängen, und meldet die Stelle.
- **P4K-Import.** Ein Wort, das der Import noch nicht kennt, etwa eine neue Art von Loadout, Frachtraum
  oder Waffenmodus, entfernt keine gespeicherten Daten mehr, sondern steht im Bericht.
- **P4K-Import.** Eine Korrektur mit einer unbekannten Zutaten-Art öffnet einen Prüffall, statt die
  Zutat stillschweigend wegzulassen.
- **P4K-Import.** Viele Korrekturen an Items mit unlesbaren Listen bremsen den Import nicht mehr aus.
