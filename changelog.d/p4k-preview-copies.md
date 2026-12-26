### Fixed

- **P4K-Import:** Die Vorschau zählt Kopien eines Items, das derselbe Import erst anlegt, nicht mehr als neue Items. Auch bei den Konzeptschiffen zeigt sie jetzt dieselben Zeilen wie das Anwenden, wenn der Import ein Schiff oder einen Hersteller neu anlegt oder ein Schiff seine Spieldaten-ID bekommt.
- **P4K-Import:** Die Anzahlen in der Liste der Importe, im Dialog zum Anwenden und im Bericht haben jetzt Tausendertrennzeichen.
- **P4K-Import:** Die Vorschau erkennt auch Verweise auf Items und Schiffe, die derselbe Import erst anlegt, etwa die Belohnung einer Ruf-Liste, und meldet dann dieselben Änderungen wie das Anwenden.
- **P4K-Import:** Die Vorschau rechnet bei Pledge-Schiffen, verschwundenen Einträgen und Konzeptschiff-Vorgaben mit den Werten, die der Import erst setzt, etwa einem neuen Herstellerkürzel oder einem zusammengeführten Schiff, und meldet damit dasselbe wie das Anwenden.
- **P4K-Import:** Die Vorschau zeigt auch die Prüffälle zu Rohstoffgruppen, die erst durch den Import entstehen, und zählt jeden doppelt aufgeführten Eintrag nur einmal. Vorschau und Anwenden übernehmen dabei beide den ersten, und der Bericht nennt die Anzahl der übrigen. Bisher galt bei Herstellern, Items, Schiffen, Rohstoffen und Bauplänen der letzte.
- **P4K-Import:** Die Vorschau zeigt geänderte Bauplan-Rezepte, neue Shop-Standorte und umbenannte Fraktionen so, wie das Anwenden sie übernimmt.
- **P4K-Import:** Das Anwenden bricht nicht mehr ab, wenn ein Schiff, ein Hersteller oder ein Rohstoff den Namen übernimmt, den ein anderer Eintrag im selben Import abgibt.
- **P4K-Import:** Teilen sich mehrere Items einen Namen, bekommt bei jedem Import dasselbe die Baupläne ihrer Kopien. Bisher entschied der Zufall.
