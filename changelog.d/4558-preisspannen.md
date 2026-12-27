### Added
- **Handelsrouten: Preisspannen.** Zu jedem Rohstoffpreis liest das Basetool etwa alle sechs Stunden bei UEX, zwischen
  welchen Preisen er im letzten Monat lag, und hält die stündlich gelesenen Preise 30 Tage lang fest. Nach einem Patch
  beginnt beides neu. Neue Einstellungen für den Betrieb: `traderoute.price-ranges.*`.
- **Handelsrouten: Preise aus dem Flug.** Trägst du im Flug einen anderen Preis als geplant ein, erweitert er beim
  Verlassen des Stopps die Spanne für alle: bis 25 % Abweichung, ohne deinen Namen und 30 Tage lang.
