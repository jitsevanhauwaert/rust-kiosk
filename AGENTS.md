# Rust Kiosk – muurscherm-app voor Home Assistant

Instructies voor elke AI-agent (Claude, OpenCode, Codex …) die in deze repo werkt.

## Wat is dit
Een eigen, gratis vervanger voor Fully Kiosk. Draait op een Samsung Galaxy Tab S5e aan de muur
en toont het Rust-dashboard van Home Assistant. Zelfde stijl en werkwijze als de Rust-launcher.

## Wat het doet
- Rust-dashboard schermvullend, scherm blijft aan, werkt als startscherm (HOME) en start na opstarten.
- Schermstand uit HA via de helper `input_select.tablet_scherm` (Aan / Uit / Nacht):
  - Uit = zwart (AMOLED-pixels uit), wakker bij aanraking of beweging (voorcamera).
  - Nacht = zwart, alleen wakker bij aanraking.
- Scherm vanzelf op Uit na X minuten zonder aanraking (instelbaar, standaard 10, 0 = nooit).
- Meldt aan HA via webhook `rust_kiosk_tablet` (batterij, laadt, beweging); HA-automatisering `rust_tablet_melding`
  zet dat in helpers. Werkt met de token van de gewone gebruiker Muurscherm (geen beheerder nodig):
  daarom `subscribe_entities` en webhook, geen `subscribe_trigger` of POST /api/states.
- Instellingen op de tablet: 5× tikken linksboven (of 3 s ingedrukt houden).

## Harde regels
- Nooit vastzitten: in de instellingen staan altijd knoppen naar Android-instellingen en ander startscherm.
- Geen geheimen in de code. De HA-token typt Jitse zelf in op de tablet.
- Camera: alleen een raster met gemiddelden, nooit beelden bewaren of versturen.
- Alle teksten en commentaar in het Nederlands, gewone taal.

## Techniek
- Kotlin, gewone Android-views (geen Compose), OkHttp voor websocket/REST. Pakket `be.jitse.rustkiosk`, minSdk 26.
- `MainActivity.kt` (scherm + standen), `HaVerbinding.kt` (HA), `Beweging.kt` (camera),
  `Bewegingsrekenaar.kt` (pure rekenregels, met tests), `Instellingen*.kt`, `OpstartOntvanger.kt`.

## Bouwen
- Elke push naar `main` → GitHub Actions (`.github/workflows/bouw.yml`): tests, APK bouwen, tekenen met
  de vaste sleutel (geheim `DEBUG_KEYSTORE`) en als Release `build-<nummer>` klaarzetten.
- Niet rechtstreeks naar `main` pushen zonder bevestiging van Jitse.
