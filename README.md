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

Weitere Befehle: `/img status`, `/img logout`.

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

Weitere Daten (Arbeitszeit, Bau-Fortschritt) erfasst die Mod erst mit den nächsten Versionen – dieser Abschnitt wird dann ergänzt.

## Entwicklung

Voraussetzung: ein installiertes **JDK 25** (Gradle/Loom laufen darauf, der Mod-Code wird trotzdem für Java 21 kompiliert).
Gradle findet es über `gradle/gradle-daemon-jvm.properties` selbst – `JAVA_HOME` muss nicht umgestellt werden.

```bash
./gradlew build        # Jar unter build/libs/
./gradlew runClient    # Testclient
```

Andere API statt `api.clan-img.net` (z. B. Dev-Server): in `config/img_blueprint/config.json` (wird beim ersten Start angelegt)
`"apiBaseUrl": "https://…"` eintragen – oder als JVM-Argument `-Dimg_blueprint.api=…` (hat Vorrang). Nur HTTPS, HTTP nur für `localhost`.
`/img status` zeigt, mit welchem Server die Mod gerade spricht.

## Lizenz

[MIT](LICENSE)
