### Changed

- **P4K-Import.** Einen reduzierten Katalog, den p4kx ohne Archivschlüssel oder mit ungelesenen
  verschlüsselten Einträgen exportiert hat, lehnt der Upload ab (Grund `incomplete_export`, mit
  Alert); einen reduzierten Katalog älter als p4kx 0.5.1 ebenso (Grund `schema_version`). Den
  Waffenschaden einer Waffe, deren Munition über ein anderes Magazin kommt (etwa beim Multitool),
  liefert der Katalog nicht; dieser Wert bleibt wie gespeichert.
- **P4K-Import.** Das Limit für den im Speicher gehaltenen Teil eines Katalogs liegt bei
  256.000.000 Byte (`krt.p4k-import.held-limit-bytes`).
