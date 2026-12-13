# WxziNetwork (Paper 26.3)

## Bauen
Voraussetzung: **Java 25** und Gradle (oder ein Gradle-Wrapper).

```
gradle build
```
Die fertige Datei liegt dann in `build/libs/WxziNetwork-1.0.0.jar`.

## Installieren
In den `plugins`-Ordner deines Paper-26.3-Servers kopieren, zusammen mit:
- **ViaVersion** und **ViaBackwards** (separate Plugins, die lädst du von der jeweiligen Download-Seite, immer die neueste Version)
- **LuckPerms** (für die Rolle im RTPQ-Alert, optional)

## Befehle
| Befehl | Wer | Funktion |
|---|---|---|
| `/setdiscord <link>` | Admin (`wxzinetwork.admin`) | Discord-Link setzen |
| `/discord`, `/dc` | alle | Discord-Link anzeigen |
| `/setlobby` | Admin | Lobby auf deine Position setzen |
| `/lobby` | alle | Zur Lobby teleportieren |
| `/rtp` | alle | GUI: Overworld (Grasblock), Nether und End = Coming Soon |
| `/rtpq` | alle | Warten auf Partner, dann gemeinsamer Random-TP (nochmal tippen = abbrechen) |
| `/tpa <Name>` / `/tpahere <Name>` | alle | Anfrage senden (60 Sek. gültig) |
| `/tpaccept` / `/tpadeny` | alle | Anfrage annehmen / ablehnen |
| `/settings` | alle | TPA, TPAHERE und RTPQ-Alerts einzeln an/aus |

## Scoreboard
Sidebar mit Titel WxziNetwork, Ping, Tode, Kills und Rang (LuckPerms-Gruppe). Aktualisiert sich jede Sekunde.

## Combat
20 Sekunden nach einem Spieler-Treffer (beide Seiten). Währenddessen gesperrt: `/rtp`, `/rtpq`, `/tpa`, `/tpahere` (und Annehmen).
Einstellbar in `config.yml` (Dauer, Mobs zählen, Tod beim Ausloggen).
