# IMG Blueprint

Client-Mod für das Team von **Clan IMG** auf `opsucht.net` (Minecraft **1.21.11**, Fabric).
Sie verbindet dein Spiel mit deinem IMG-Konto: Stempeluhr für ein Ticket, die sich bei Inaktivität selbst pausiert,
ein Zähler, wie viele Blöcke du für das Ticket gebaut hast, und – als Vorschau für die Clan-Leitung – die Clan-IMG-Bank.

> Die Mod funktioniert nur mit einem **Team-Account** von clan-img.net. Befehle: `/img login|logout`, `/img timer start|stop`
> und – nur mit der Discord-Rolle Clan-Leader – `/img bank`. `/img` allein zeigt die Befehle.

## Installation

1. Einen Launcher mit Fabric-Unterstützung nutzen (z. B. Prism Launcher, Modrinth App, MultiMC oder den offiziellen Fabric-Installer).
2. Ein Profil mit **Minecraft 1.21.11** und **Fabric Loader ≥ 0.20.1** anlegen.
3. **Fabric API** für 1.21.11 und `img_blueprint-<version>.jar` in den `mods`-Ordner legen.
4. Spiel starten.

## Anmelden

1. Ingame `/img login` eingeben (oder gleich `/img timer start` – beim ersten Mal startet das ebenfalls die Anmeldung).
2. Die Mod öffnet `clan-img.net/link/minecraft` im Browser und zeigt einen Code im Chat (z. B. `K7Q-2MF`).
3. Auf der Website prüfen, ob der Code übereinstimmt, und **Autorisieren** klicken. Kam die Anmeldung über `/img timer start`,
   öffnet sich danach direkt die Ticket-Auswahl.

Abmelden: `/img logout` trennt dieses Gerät vom IMG-Konto. Alternativ clan-img.net → Profil → **Verknüpfungen** →
*Minecraft (Mod)*.

## Stempeluhr

- `/img timer start` – öffnet sofort ein Fenster: im Dropdown das Ticket wählen (nur Tickets, denen du zugewiesen bist, z. B. `A042`),
  dann **Einstempeln**. Nur auf opsucht.net oder dem Clan-Server. Es ist dieselbe Schicht wie die Stempelkarte auf clan-img.net.
- **Automatische Pause:** Bewegst du dich 5 Minuten nicht und setzt/baust keine Blöcke ab, pausiert die Uhr (die Leerlaufzeit
  wird nicht bezahlt). Sobald du dich wieder bewegst oder baust, läuft sie für dasselbe Ticket weiter.
- `/img timer stop` – stempelt sofort aus (ohne Fenster). Danach läuft nichts mehr automatisch weiter.
- Beim Verlassen des Servers und beim Schließen des Spiels wird ausgestempelt. Bricht die Verbindung ab, beendet der Server
  die Schicht nach 5 Minuten ohne Lebenszeichen selbst.

## Gebaute Blöcke

Solange die Uhr für ein Ticket läuft, zählt die Mod jeden Block, den **du** setzt und den der Server bestätigt. Im Ticket auf
clan-img.net steht unter **Auftragsstatus** die Gesamtzahl; ein Klick zeigt die Tabelle mit allen Blöcken.

Dein Minecraft-Passwort bzw. Microsoft-Token verlässt nie dein Spiel: Die Mod beweist den Besitz deines
Accounts über Mojangs Session-Server (wie beim Betreten eines Servers).

## Bank (Vorschau)

`/img bank` öffnet die **Clan IMG Bank**: eigenes Fenster im Pixel-Neon-Stil mit Gesamtvermögen, virtuellen Konten,
Überweisung, Einzahlen, Abheben, Daueraufträgen, Zielbeständen und Einstellungen.

- **Nur für die Discord-Rolle Clan-Leader** (`1336789042922258627`). Die Mod liest die Rolle aus `/mod/me` (`roles.leader`, API-Variable `CLAN_LEADER_ROLE`).
  Ohne die Rolle taucht `bank` nicht in den Befehlsvorschlägen auf; wer es trotzdem eintippt, bekommt
  „Dafür hast du keine Berechtigung.“ Der Befehl wird nie an den Minecraft-Server geschickt.
- **Nur Testdaten:** Alles läuft im Spiel selbst. Es wird nichts gebucht, nichts an die API oder den Server gesendet und
  es werden keine Items bewegt. Änderungen bleiben bis zum Neustart des Spiels.
- **Scharf in jeder Auflösung:** Das Fenster wird auf einem festen Raster gezeichnet und in echte Bildschirmpixel umgerechnet
  (Full HD: 2 px je Einheit, 4K: 4 px) – unabhängig von der GUI-Skalierung. Bedienung mit Maus, Mausrad, Tab, Enter und Esc.

Vorschau ohne Spiel: `BANK_PREVIEW_DIR=/tmp/bank ./gradlew test --tests '*BankPreviewTest'` legt PNGs aller Seiten ab.

## Datenschutz

**Was beim Anmelden gespeichert wird (auf clan-img.net):**
- Minecraft-UUID und -Name (von Mojang bestätigt) an deinem IMG-Konto,
- ein Gerät pro Anmeldung: Name (Betriebssystem, z. B. „Minecraft · Windows 11“), Zeitpunkt der Anmeldung, zuletzt aktiv, letzte IP-Adresse,
- ein Sicherheitsprotokoll (Anmelden, Token-Erneuerung, Abmelden, Sperren) mit Zeitpunkt und IP-Adresse,
- Tokens nur als Prüfsumme (SHA-256) – niemand bei Clan IMG kann sie lesen.

**Auf deinem Rechner:** `config/img_blueprint/credentials.json` enthält dein persönliches Token
(auf Linux/macOS nur für deinen Benutzer lesbar). Gib die Datei nie weiter.

**Löschen / Entknüpfen:**
- Website → Profil → **Verknüpfungen** → *Minecraft (Mod)*: einzelne Geräte abmelden oder ganz **entknüpfen**.
- Beim Löschen deines IMG-Kontos werden alle Geräte, Tokens und Protokolleinträge der Mod mitgelöscht.

**Stempeluhr:** Beginn und Ende jeder Schicht, Server (opsucht.net oder Clan-Server) und das Ticket – wie bei der
Stempelkarte im Web (als Grund steht automatisch „Gebaut an AXXX (Mod)“). Ob du aktiv bist, prüft die Mod nur **lokal** (Zeitpunkt der letzten
Bewegung bzw. Block-Aktion); an den Server geht davon nur, wie viele Sekunden Leerlauf bei einer Pause abgezogen werden.

**Gebaute Blöcke (nur bei laufender Stempeluhr):** je gesetztem Block nur das Item (z. B. `minecraft:oak_planks`), der Zeitpunkt
und das Ticket. **Keine** Koordinaten, keine anderen Spieler, kein Chat. Bricht die Verbindung ab, liegen noch nicht gesendete
Blöcke kurz in `config/img_blueprint/block-queue-*.json`. Beim Löschen deines IMG-Kontos bleiben die Zahlen am Ticket, aber ohne
Bezug zu dir.

## Entwicklung

Voraussetzung: ein installiertes **JDK 25** (Gradle/Loom laufen darauf, der Mod-Code wird trotzdem für Java 21 kompiliert).
Gradle findet es über `gradle/gradle-daemon-jvm.properties` selbst – `JAVA_HOME` muss nicht umgestellt werden.

```bash
./gradlew build        # Jar unter build/libs/
./gradlew runClient    # Testclient
```

Server wechseln: in `config/img_blueprint/config.json` `"environment": "production"` (Standard, `api.clan-img.net`) oder
`"develop"` (Entwicklungs-API) eintragen und das Spiel neu starten; jede Umgebung hat ihre eigene Anmeldung (`credentials.json` bzw. `credentials-develop.json`). Ändert sich der Dev-Server, dort `developApiBaseUrl` anpassen.
Für eine lokale API gilt beim Start das JVM-Argument `-Dimg_blueprint.api=http://localhost:8000` vorrangig (HTTP nur für `localhost`).

## Lizenz

[MIT](LICENSE)
