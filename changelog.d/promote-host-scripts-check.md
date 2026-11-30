### Changed

- **Betrieb.** Die Freigabe nach `stable` vergleicht vorab die Host-Skripte der neuen Version mit
  denen der laufenden. Ändert sich eines, hält sie vor der Freigabe an, bis bestätigt ist, dass die
  Skripte auf beiden Servern installiert sind. So bleibt ein Update nicht mehr unbemerkt am Server
  hängen.
