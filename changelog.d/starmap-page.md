### Added

- **Die Sternenkarte ist da**, im Menü unter *Einsatz & Flotte*: Sie zeichnet alle Systeme mit ihren
  Sprungverbindungen, Planeten, Monden und Orten, listet daneben die Orte nach Himmelskörper und passt
  sich an Desktop, Tablet und Handy an.
- Auf der Sternenkarte geht man mit Maus, Finger, Tastatur oder den Knöpfen in Systeme, Planeten und
  Monde hinein und wieder hinaus. Das Sternenfeld im Hintergrund lässt sich im Kartenmenü ausschalten.
- Im Kartenmenü der Sternenkarte wählt man zwischen der Aufsicht und dem Schema, einem Baum ohne
  Entfernungen, in dem auch volle Planeten lesbar bleiben.
- Die Sternenkarte hat eine 3D-Ansicht: Planeten und Monde lassen sich drehen, Orte auf der Rückseite
  nennt die Liste. Sie wird erst geladen, wenn man sie wählt, und braucht WebGL 2.
- Ist auf der Sternenkarte neben einem Planeten, einem Mond oder dem Stern kein Platz, steht der Name
  etwas entfernt, und eine dünne Linie verbindet beide. Beim Bewegen der Karte bleiben die Namen
  der Himmelskörper meist sichtbar.
- Die Sternenkarte hat eine Suche über alle Systeme. Sie findet Orte nach deutschem und englischem
  Namen, UEX-Name und -Code sowie nach ihren Terminals und Läden.
- Ein Ort auf der Sternenkarte zeigt seine Details: Lage, Waffenruhe, Überwachung und Fraktion, seine
  Ausrüstung mit der Herkunft jeder Angabe, die Raffinerieausbeute und die Beschreibung des Spiels.
- Die Orte der Sternenkarte lassen sich nach Art und Ausrüstung filtern. Die Filter gelten für alle
  Systeme, stehen als Chips auf der Karte und werden je Browser gemerkt.
- Die Sternenkarte findet alle Orte, die eine Ware kaufen oder verkaufen oder einen Gegenstand führen,
  den besten Preis zuerst und mit dem Alter des Preises.
- *Nur Orte mit Bestand* zeigt auf der Sternenkarte allein die Orte, an denen eigener Bestand oder
  Bestand der Einheit liegt.
- *Über Hurston* in der Ortsliste zählt, was auf einem Himmelskörper oder in einem System liegt, und
  nennt dort die besten Preise einer Ware. Ein Tipp auf eine Zahl filtert die Karte.
- Der Reiter *Handel* eines Ortes nennt je Warenterminal Verladung, größte Kiste und die Preise mit
  Angebot, Nachfrage und Alter. Ein abgelaufener Preis bleibt gedämpft stehen.
- Der Reiter *Läden* zeigt die Läden eines Ortes und ihre Artikel mit Preis und Alter, durchsuchbar und
  seitenweise geladen. Neu: `starmap.shops.old-after-days` (30) legt fest, ab wann ein Preis als alt gilt.
- Der Reiter *Bestand* zeigt, was an einem Ort liegt: das eigene Lager, Inventar, die eigenen Schiffe
  und Raffinerieaufträge sowie Lager und Aufträge der Einheit. Man sieht dort nur, was auch die
  jeweilige Seite zeigt; ein Link führt gefiltert dorthin.
- Zwei Ebenen im Kartenmenü, *Mein Bestand* und *Bestand der Einheit*, markieren die Orte, Monde und
  Planeten mit Bestand. Neu: `STARMAP_FILTER_BUDGET` (120) begrenzt solche Abfragen je Mitglied und
  Minute.
- Die Adresse der Sternenkarte nennt Ort, Reiter und Filter und lässt sich so als Link teilen; Zurück
  führt zum vorigen Ort.
- Die offene Sternenkarte bleibt aktuell: Preise und Bestand ändern sich an Ort und Stelle, neue
  Kartendaten holt der Knopf *Neue Kartendaten zeigen*. Ein Tipp zählt auch, wenn sich die Liste im
  selben Moment ändert.
- Der Schnellzugriff findet Orte der Sternenkarte, auch über ihre Terminals und Läden (`ort:`), und
  öffnet die Karte dort.
- Hinter Ortsnamen in Lager, Hangar, Inventar, Raffinerie, Aufträgen, Einsätzen, Beschaffung und
  Materialpreisen steht ein Kartensymbol, das den Ort auf der Sternenkarte öffnet. Die Materialseite
  führt zu allen Verkaufs- und Kauforten auf der Karte.
