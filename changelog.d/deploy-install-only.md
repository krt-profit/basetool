### Added

- **Release installieren, ohne es zu starten.** `deploy.sh --install-only` richtet eine Version auf dem
  Server vollständig ein und startet nichts. So lassen sich bei einer Wiederherstellung zuerst die
  Datenbanken zurückspielen; der Deploy-Timer wartet, bis `deploy.sh --reapply` die Version startet. Die
  Anleitung zur Wiederherstellung (`docs/backup.md`) nutzt das und prüft das Löschregister, bevor sie
  die Datenbank ersetzt.
