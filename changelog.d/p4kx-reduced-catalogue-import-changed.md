### Changed

- **P4K-Import.** Einen reduzierten Katalog, den p4kx ohne Archivschlüssel oder mit ungelesenen
  verschlüsselten Einträgen exportiert hat, lehnt der Upload ab (Grund `incomplete_export`, mit
  Alert). Werte, die der Katalog ausdrücklich nicht liefern kann (Waffenschaden ohne
  Munitionsverknüpfung, Bergungswerte mancher Modifikatoren), bleiben wie gespeichert.
- **P4K-Import.** Das Limit für den im Speicher gehaltenen Teil eines Katalogs liegt bei
  256.000.000 Byte (`krt.p4k-import.held-limit-bytes`).
