### Fixed

- **Patchwechsel.** Hängt eine andere Transaktion, bricht das Auslösen nach 20 Sekunden Warten auf
  eine Sperre ab und meldet einen Konflikt, statt nach dem Zeitlimit der Seite unbemerkt doch noch
  zu buchen.
