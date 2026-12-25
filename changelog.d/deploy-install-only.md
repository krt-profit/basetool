### Added

- **Release installieren, ohne es zu starten.** `deploy.sh --install-only` richtet eine Version auf dem
  Server vollständig ein und startet nichts. So lassen sich bei einer Wiederherstellung zuerst die
  Datenbanken zurückspielen; bis `deploy.sh --reapply` die Version startet, warten Deploy-Timer und
  Container-Aufräumjob, und `deploy.sh` lehnt jeden anderen Start ab. Nur ein Neustart des Servers
  startet die Dienste trotzdem. Die Anleitung zur Wiederherstellung (`docs/backup.md`) nutzt das, findet
  die passende Version zu einer Sicherung und prüft das Löschregister, bevor sie die Datenbank ersetzt.
