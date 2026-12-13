### Fixed

- **P4K-Import.** Ein reduzierter Katalog mit einer einzelnen übergroßen Loadout-Zeile wird beim
  Upload als `too_large` abgelehnt, statt beim APPLY den Heap des Backends zu erschöpfen. Das
  Limit pro Zeile liegt bei 16.000.000 Byte (`krt.p4k-import.loadout-row-limit-bytes`); die größte
  Zeile des reduzierten LIVE-Exports misst 1,7 MB.
