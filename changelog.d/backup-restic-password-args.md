### Security

- **Betrieb.** Die Restic-Beispiele im Backup-Handbuch lesen die Zugangsdatei jetzt erst im
  Restic-Prozess. Das Repository-Passwort steht damit nicht mehr in der Befehlszeile, die `sudo`
  und auditd protokollieren. Zusätzlich maskiert das Monitoring Passwort-, Secret- und
  Token-Zuweisungen in den Host-Auth- und Audit-Logs, bevor sie in Loki landen.
