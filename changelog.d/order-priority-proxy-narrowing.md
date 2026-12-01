### Fixed

- **Aufträge.** Eine Prioritätsänderung schreibt keine Hibernate-Warnung „Narrowing proxy to class
  …Squadron“ mehr ins Backend-Log: Die ausführende Staffel einer Übergabe ist als Org-Einheit
  gemappt, sodass dieselbe Einheit innerhalb einer Anfrage nur noch ein Objekt ist.
