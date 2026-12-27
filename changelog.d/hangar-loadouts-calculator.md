### Added

- **Loadout-Rechner (Backend):** Das Basetool berechnet auf Anfrage, was ein Loadout ergibt: Schaden je Waffe und gesamt, Raketen, Schilde, Energie, Kühlung, Laderaum sowie Flug-, Quantenflug- und Signaturwerte je Teil. Fehlt zu einem Teil ein Wert, ist die Summe unvollständig und nennt das Teil. Es wird nichts gespeichert.
- **Loadout-Rechner:** Der Schaden pro Sekunde einer Waffe, die eine Abfolge feuert, rechnet mit den Pausen aus den Spieldaten statt mit der Feuerrate eines Schritts. Er bleibt eine Schätzung und fehlt, solange eine Pause fehlt oder null ist.
- **Loadout-Rechner (Backend):** Fest verbaute Teile zählen mit, auch wenn sie kein eigener Gegenstand sind. Teile, die der Export einbaut, aber nicht beschreibt, gelten als ohne Verbrauch; die Summe ist dann als Annahme gekennzeichnet.
- **Loadout-Rechner (Backend):** Der Schaden steht zusätzlich getrennt nach Waffengruppen: was der Pilot abfeuert und jeder Turm mit eigener Bedienung für sich. Ohne eigene Zuordnung gilt eine Vorgabe aus den Spieldaten.
- **Loadout-Rechner:** Als Frachtraum zählt nur der normale Laderaum, nicht der Speicher von Werkbänken und für Bergbau. Baust du ein anderes Frachtmodul ein, bleibt der Wert unvollständig und nennt das Teil, weil die Spieldaten dessen Zweck nicht angeben.
