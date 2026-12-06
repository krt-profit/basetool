### Changed

- **Abhängigkeiten.** Aktuelle Images für lego 5.9, blackbox-exporter 0.30, node-exporter 1.13.1,
  nginx 1.31.10 und Redis 8 sowie commons-lang3 3.22. Keine Änderung an Oberfläche oder
  Konfiguration.
- **Zertifikate.** Neue TLS-Zertifikate tragen einen ECDSA-P-384-Schlüssel, wie Let's Encrypt es
  jetzt empfiehlt; der Wechsel kommt mit der nächsten Verlängerung.
- **Build und CI.** Playwright 1.65.2, Checkstyle 14.5, shfmt 3.15, Node.js 26.14, Trivy 0.77,
  Redoc 3.3, ansible-core 2.22.1, Prettier 3.10.2, Stylelint 18.2 und glob 15.
