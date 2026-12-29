### Added
- **Handelsrouten: Preisspannen.** Zu jedem Rohstoffpreis liest das Basetool etwa alle sechs Stunden bei UEX, zwischen
  welchen Preisen er im letzten Monat lag, und hält die stündlich gelesenen Preise 30 Tage lang fest. Nach einem Patch
  beginnt beides neu. Neue Einstellungen für den Betrieb: `traderoute.price-ranges.*`.
- **Handelsrouten.** Ein vom Plan abweichender Preis kann beim Verlassen des Stopps oder beim Abschließen des
  Flugs am letzten Stopp die gemeinsame Preisspanne erweitern. Er zählt anonym für 30 Tage, wenn er höchstens
  25 % vom zuletzt gemeldeten Preis abweicht.
