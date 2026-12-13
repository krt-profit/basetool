### Added

- **Schiffskatalog.** Der P4K-Import liest den gepflegten Pledge-Datensatz von p4kx 0.5.1: Schiffe, die RSI verkauft, die aber noch nicht flugbereit sind, werden als Konzeptschiffe markiert und zeigen ihren Stand („Im Konzept" / „In Produktion"); fehlt ein solches Schiff im Katalog, legt der Import es auf Wunsch an. Unklare Fälle landen in der Prüfliste, und ein Lauf, der zu viele Markierungen auf einmal ändern würde, wartet auf die Bestätigung des Admins.
- **Schiffskatalog.** Schiffstypen tragen ihre RSI-Identität (RSI-Schiffs-ID, Shop-Slug und Shopname). Darüber finden der UEX-Abgleich, die Vorschläge der Loaner-Matrix und der Exchange (`rsiName`) ein Schiff auch dann, wenn sein Name abweicht.
