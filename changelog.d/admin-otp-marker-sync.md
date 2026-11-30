### Security

- **Admins.** Das Basetool pflegt die Keycloak-Rolle, die bei der Anmeldung einen zweiten Faktor
  verlangt, jetzt selbst: Wer im Basetool Admin wird oder es nicht mehr ist, bekommt sie automatisch
  zugewiesen oder entzogen, und der tägliche Abgleich korrigiert Abweichungen. Bisher musste das von
  Hand geschehen, und ein vergessener Eintrag ließ einen Admin ohne zweiten Faktor herein.
