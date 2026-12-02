# IMG Blueprint

Client-Mod für das Team von **Clan IMG** auf `opsucht.net` (Minecraft **1.21.11**, Fabric).
Sie verbindet dein Spiel mit deinem IMG-Konto – Grundlage für Stempeluhr, Bau-Tracking, HUD und Ticket-Chat.

> Die Mod funktioniert nur mit einem **Team-Account** von clan-img.net. Ohne Anmeldung macht sie nichts außer `/img login` anzubieten.

## Installation

1. Einen Launcher mit Fabric-Unterstützung nutzen (z. B. Prism Launcher, Modrinth App, MultiMC oder den offiziellen Fabric-Installer).
2. Ein Profil mit **Minecraft 1.21.11** und **Fabric Loader ≥ 0.20.1** anlegen.
3. **Fabric API** für 1.21.11 und `img_blueprint-<version>.jar` in den `mods`-Ordner legen.
4. Spiel starten.

## Anmelden

1. Ingame `/img login` eingeben.
2. Die Mod öffnet `clan-img.net/link/minecraft` im Browser und zeigt einen Code im Chat (z. B. `K7Q-2MF`).
3. Auf der Website prüfen, ob der Code übereinstimmt, und **Autorisieren** klicken.

Weitere Befehle: `/img status`, `/img logout`, `/img api production|develop`.

## Stempeluhr

- `/img timer start` – einstempeln (nur auf opsucht.net oder dem Clan-Server). Es ist dieselbe Schicht wie die Stempelkarte auf clan-img.net.
- `/img timer stop` – öffnet ein Fenster: kurz angeben, woran du gearbeitet hast, optional das Ticket wählen.
- `/img timer` – zeigt, seit wann du eingestempelt bist.
- Automatisch gestoppt wird nach **5 Minuten ohne Bau-Aktivität** (Blöcke setzen/abbauen), beim Verlassen des Servers und beim
  Schließen des Spiels. Die Leerlaufzeit davor wird nicht bezahlt. Bricht die Verbindung ab, beendet der Server die Schicht nach
  5 Minuten ohne Lebenszeichen selbst.

Dein Minecraft-Passwort bzw. Microsoft-Token verlässt nie dein Spiel: Die Mod beweist den Besitz deines
Accounts über Mojangs Session-Server (wie beim Betreten eines Servers).

## Datenschutz

**Was beim Anmelden gespeichert wird (auf clan-img.net):**
- Minecraft-UUID und -Name (von Mojang bestätigt) an deinem IMG-Konto,
- ein Gerät pro Anmeldung: Name (Betriebssystem, z. B. „Minecraft · Windows 11“), Zeitpunkt der Anmeldung, zuletzt aktiv, letzte IP-Adresse,
- ein Sicherheitsprotokoll (Anmelden, Token-Erneuerung, Abmelden, Sperren) mit Zeitpunkt und IP-Adresse,
- Tokens nur als Prüfsumme (SHA-256) – niemand bei Clan IMG kann sie lesen.

**Auf deinem Rechner:** `config/img_blueprint/credentials.json` enthält dein persönliches Token
(auf Linux/macOS nur für deinen Benutzer lesbar). Gib die Datei nie weiter.

**Löschen / Entknüpfen:**
- `/img logout` meldet dieses Gerät ab.
- Website → Profil → **Verknüpfungen** → *Minecraft (Mod)*: einzelne Geräte abmelden oder ganz **entknüpfen**.
- Beim Löschen deines IMG-Kontos werden alle Geräte, Tokens und Protokolleinträge der Mod mitgelöscht.

**Stempeluhr:** Beginn und Ende jeder Schicht, Server (opsucht.net oder Clan-Server), optional das Ticket und dein Grund beim
Ausstempeln – genau wie bei der Stempelkarte im Web. Ob du baust, prüft die Mod nur **lokal** (Zeitpunkt der letzten Block-Aktion);
an den Server geht davon nur, wie viele Sekunden Leerlauf beim automatischen Stopp abgezogen werden.

Bau-Fortschritt (Blöcke pro Auftrag) erfasst die Mod erst mit einer der nächsten Versionen – dieser Abschnitt wird dann ergänzt.

## Entwicklung

Voraussetzung: ein installiertes **JDK 25** (Gradle/Loom laufen darauf, der Mod-Code wird trotzdem für Java 21 kompiliert).
Gradle findet es über `gradle/gradle-daemon-jvm.properties` selbst – `JAVA_HOME` muss nicht umgestellt werden.

```bash
./gradlew build        # Jar unter build/libs/
./gradlew runClient    # Testclient
```

Server wechseln ingame: `/img api production` (Standard, `api.clan-img.net`) oder `/img api develop` (Entwicklungs-API).
Die Auswahl wird in `config/img_blueprint/config.json` gespeichert (`/img api` zeigt den genauen Pfad); jede Umgebung hat ihre
eigene Anmeldung (`credentials.json` bzw. `credentials-develop.json`). Ändert sich der Dev-Server, dort `developApiBaseUrl` anpassen.
Für eine lokale API gilt beim Start das JVM-Argument `-Dimg_blueprint.api=http://localhost:8000` vorrangig (HTTP nur für `localhost`).

## Lizenz

[MIT](LICENSE)
