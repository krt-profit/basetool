### Added
- **Handelsrouten: Preisspannen.** Zu jedem Rohstoffpreis liest das Basetool etwa alle sechs Stunden bei UEX, zwischen
  welchen Preisen er im letzten Monat lag, und hält die stündlich gelesenen Preise 30 Tage lang fest. Nach einem Patch
  beginnt beides neu. Neue Einstellungen für den Betrieb: `traderoute.price-ranges.*`.
