### Added

- **Loadout-Rechner (Backend):** Das Basetool berechnet auf Anfrage, was ein Loadout ergibt: Schaden je Waffe und gesamt, Raketen, Schilde, Energie, Kühlung, Laderaum sowie Flug-, Quantum- und Signaturwerte je Teil. Fehlt zu einem Teil ein Wert, ist die Summe unvollständig und nennt das Teil. Es wird nichts gespeichert.
- **Loadout-Rechner (Backend):** Fest verbaute Teile zählen mit, auch wenn sie kein eigener Gegenstand sind. Teile, die der Export einbaut, aber nicht beschreibt, gelten als ohne Verbrauch; die Summe ist dann als Annahme gekennzeichnet.
