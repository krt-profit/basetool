### Fixed

- **Admin-OTP-Rolle in Keycloak.** Das Backend hält die Keycloak-Rolle `Admin`, die beim Admin-Login
  den zweiten Faktor verlangt, wieder selbst aktuell. Bisher lehnte Keycloak jeden Abgleich mit 403
  ab, weil `backend-service` kein `view-realm` hat; der Alert `AdminOtpMarkerOutOfStep` blieb
  deshalb dauerhaft an. Der Abgleich nutzt jetzt nur noch `view-users` und `manage-users`.
