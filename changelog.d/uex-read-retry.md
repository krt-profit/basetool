### Fixed

- **UEX-Abgleich.** Ein kurzer Aussetzer bei UEX lässt den täglichen Abgleich nicht mehr scheitern:
  Ein abgebrochener Abruf wird nach einer kurzen Pause bis zu zweimal wiederholt. Bisher fehlten
  danach bis zum nächsten Lauf, also bis zu einen Tag lang, etwa die Raffinerie-Ausbeuten.
