### Added

- **Loaner-Matrix.** Das Basetool liest den RSI-Artikel „Loaner Ship Matrix“ einmal pro Woche und
  hebt jede Fassung auf. Auf der neuen Seite „Loaner-Matrix“ unter Stammdaten ordnen Admins jeden
  Text des Artikels Schiffstypen zu; eine Revision gilt als Ganzes, sobald alle ihre Texte geklärt
  sind, und zeigt vorher, wie viele Mitglieder Loaner bekämen oder verlören.
- **Loaner-Matrix: Paare und frühere Revisionen.** Admins schalten einzelne Paare zu oder ab und
  können eine frühere Revision wieder in Kraft setzen. Streicht eine Revision mehr als die Hälfte
  der Zeilen, wartet sie auf einen Admin, der davon per Hinweis und Benachrichtigung erfährt. Eine
  wartende Revision nennt neben jeder neuen und entfallenden Zeile die Paar-Einstellungen, die sie
  überflüssig macht.
- **Konzeptschiffe.** Jeder Schiffstyp zeigt seinen Status: „Konzeptschiff“ für ein Schiff, das RSI
  als nicht flugbereit führt, oder „Nicht im Spiel“. Admins legen in den Schiffsdaten je Typ fest,
  ob die Quellen entscheiden oder ob er ein Konzeptschiff oder flugbereit ist.
- **Hangar: Konzeptschiffe.** „Meine Schiffe“, der Hangar eines Mitglieds in der Administration und
  der Import nehmen Konzeptschiffe auf; sie sind immer gepledged und zählen in keiner
  Einsatzbereitschaft mit. Die Org-Einheit führt sie in einem eigenen Kasten „Nicht flugbereit“.
- **Hangar: Loaner.** Zu deinen Konzeptschiffen führt „Meine Schiffe“ die Loaner, die RSI laut
  Loaner-Matrix dafür verleiht, je Typ einmal, mit dem Chip „Loaner“ und dem Filter
  „Alle · Schiffe · Loaner“. Standort, Ausrüstung und Einheit stellst du selbst ein; ein Loaner
  endet, sobald keines deiner Schiffe ihn mehr gewährt.
- **Loaner ausblenden.** Einen Loaner, den du nicht nutzt, blendest du aus; er zählt dann nirgends
  mehr mit und wird keinem Einsatz angeboten, auch wenn er geht und wiederkommt. Admins können
  Loaner im Hangar eines Mitglieds ebenso bearbeiten und ausblenden; das Mitglied wird
  benachrichtigt.
- **Loaner in Org-Einheit, Schiffsdaten und Einsätzen.** Ein Loaner zählt in der Org-Einheit als
  Schiff seines Typs („davon n Loaner“), die Schiffsdaten zeigen in der Spalte „Loaner“, was jeder
  Typ gewährt, und einer Einheit kannst du den Loaner eines Teilnehmers zuteilen. Eine Einheit ohne
  Schiff zeigt „nur Typ“ und behält Typ und Namen, wenn ihr Loaner endet.
- **Benachrichtigung: Hangar vom Schiffskatalog geändert.** Du erfährst einmal je Änderung, welche
  deiner Schiffstypen als Konzeptschiff oder flugbereit gelten und welche Loaner du bekommst oder
  verlierst; die Benachrichtigung lässt sich stummschalten.
- **Hangar-Import: Loaner.** Ein CCU-Game-Export führt Loaner wie eigene Schiffe; der Import fragt
  je möglichem Loaner, ob er ihn überspringen oder als eigenes Schiff importieren soll. Schiffe, die
  ein früherer Import aus Loanern angelegt hat, nennt er zum Löschen, und bekommst du später Loaner
  eines solchen Typs, erfährst du es per Benachrichtigung. Wer mit CCU Game importiert hat, sollte
  einmal neu importieren.
- **Datenaustausch: Loaner.** Verbundene Anwendungen lesen den Status jedes Schiffstyps, deine
  Loaner und die Loaner-Matrix und ändern Standort, Ausrüstung, Einheit und Ausblenden deiner
  Loaner; jede Änderung lässt sich unter „Verbundene Anwendungen“ zurücknehmen. Bestehende
  Freigaben decken das ab. Will eine Anwendung viele Loaner auf einmal ausblenden, zeigt die
  Bestätigung, welche Loaner-Typen es trifft.
- **Datenauskunft.** Die Datenauskunft führt deine Loaner in einem eigenen Abschnitt.
- **Hangar während einer Katalog-Aktualisierung.** Ändert gerade eine Katalog-Aktualisierung die
  Loaner, wartet eine Schiffsänderung höchstens kurz und meldet sonst „Der Katalog wird gerade
  aktualisiert …“, ohne etwas zu speichern; ein P4K-Import hält den Hangar nicht mehr auf.
  Verbundene Anwendungen erhalten dafür den Fehler `HANGAR_LOANERS_BUSY`.
