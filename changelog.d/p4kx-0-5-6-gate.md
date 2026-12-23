### Changed

- **P4K-Import.** Der Import liest nur noch den Basetool-Katalog von p4kx 0.5.6 oder neuer; ältere
  Exporte lehnt die Prüfung ab. Der Teil des Katalogs im Speicher darf jetzt 512.000.000 Byte
  umfassen (`krt.p4k-import.held-limit-bytes`).
