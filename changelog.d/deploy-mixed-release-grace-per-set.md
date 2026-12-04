### Fixed

- **Deploy: kein falscher `DeployFailed` mehr bei einer Promotion.** Ein früher gesehener, längst
  beendeter Mischstand der `:stable`-Tags zählt nicht mehr gegen die nächste Promotion; die
  900-s-Frist läuft je gemischtem Satz neu.
