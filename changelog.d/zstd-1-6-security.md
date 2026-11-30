### Security

- **P4K-Import.** zstd-jni 1.6.0 schließt CVE-2026-124851: Beim Entpacken manipulierter
  zstd-Daten konnte nicht initialisierter Speicher sichtbar werden. Der P4K-Import entpackt die
  Spieldateien über genau diesen Weg.
