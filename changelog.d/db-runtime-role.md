### Security

- **Backend-Datenbanklogin ohne Schemarechte.** Das laufende Backend meldet sich mit einer eigenen
  Rolle an, die nur Daten lesen und schreiben darf und keine Tabelle besitzt; die
  Datenbankmigrationen laufen vor jedem Start des Backends in einem eigenen, kurzen Schritt mit der
  Eigentümerrolle. Ein kompromittiertes Backend kann damit keine Tabellen mehr ändern oder löschen.
