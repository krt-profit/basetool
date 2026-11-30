### Security

- **Datenbank-Logins.** Backend und Keycloak melden sich an ihrer Datenbank nicht mehr als
  Superuser an, sondern mit einer eigenen Rolle ohne Sonderrechte, der nur ihre eigene Datenbank
  gehört. Ein kompromittierter Dienst kann damit keine Rollen anlegen, keine fremden Datenbanken
  lesen und keine Programme im Datenbank-Container starten.
