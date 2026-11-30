### Security

- **Betrieb.** Die Freigabe nach `stable` löst die fünf Images einer Version jetzt einmal zu festen
  Digests auf. Scan, Freigabe, Signaturprüfung und Umtaggen arbeiten nur noch mit dieser Liste. Ein
  während der Freigabe verschobener Tag kann so kein ungeprüftes Image mehr nach `stable` bringen.
