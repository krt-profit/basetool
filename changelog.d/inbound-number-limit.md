### Security

- **Zahleneingaben.** Das Basetool lehnt Dezimalzahlen mit extrem großen oder kleinen Exponenten
  jetzt an zentraler Stelle ab, bevor es mit ihnen rechnet. Das gilt für Formulare, Anfragen,
  Preise in hochgeladenen Hangar-Dateien und die Preise von UEX und dem SC Wiki; normale Beträge
  sind nicht betroffen.
- **Überweisungsgebühr.** Der Server nimmt nur noch einen Satz von 0 bis unter 100 % mit höchstens
  vier Nachkommastellen an. Die Einstellungsseite nennt bei einem ungültigen Satz jetzt den
  erlaubten Bereich.
