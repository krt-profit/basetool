### Fixed

- **P4K-Import:** Ein Bauplan, dessen Item mit einem gleichnamigen zusammengefasst ist, wird jetzt diesem Item zugeordnet, statt zu fehlen; tragen mehrere Items den Namen, bekommt ihn ein sichtbares vor einem ausgeblendeten, und eine bestehende Zuordnung bleibt. Der erste Import nach dem Update meldet deshalb einmalig neue Baupläne. Doppelte Baupläne entfallen; weicht ein Bauplan in Zutaten oder Bauzeit ab, nennt der Bericht den Konflikt mit den anderen Bauplänen des Items. Auch ein schon gespeicherter doppelter Bauplan steht jetzt im Bericht.
- **P4K-Import:** Tragen zwei Baupläne oder zwei Aufträge im Export dieselbe Nummer, bleiben die gespeicherten Werte stehen und der Bericht zählt die Einträge, statt Werte zu vertauschen.
- **P4K-Import:** Ist der Anzeigename eines Steckplatzes kein gültiger Textschlüssel, bleibt die gespeicherte Ausstattung stehen und der Bericht nennt den Wert, statt den Schlüssel still zu löschen.
