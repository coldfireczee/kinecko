# Kinečko

Jednoduchá Android appka na hledání a přehrávání videí z prehraj.to s vlastním UI.

## Jak to funguje
1. **Přihlášení**: při prvním spuštění se otevře web prehraj.to. Přihlásíš se a klepneš na **Hotovo**. Appka si heslo nikdy nevidí, uloží jen cookies.
2. **Hledání**: tmavá mřížka s náhledy, délkou a velikostí. Při scrollování se samy načítají další stránky. Appka si pamatuje posledních 8 hledání.
3. **Přehrávání**: appka otevře stránku videa ve skryté WebView, vytáhne přímou adresu streamu a pustí ji v ExoPlayeru (fullscreen, na šířku, ±10 s, titulky, pamatuje si pozici).
   Když se stream najít nepodaří, pustí se video přes jejich web (záložní režim).

## Sestavení APK
1. Nainstaluj **Android Studio** (stačí aktuální verze).
2. `File → Open` → vyber složku `Kinecko`. Počkej na Gradle sync (poprvé to trvá pár minut, stahuje se toho hodně).
3. Telefon připoj přes USB s povoleným **ladění USB** a klikni na ▶ Run.
   Nebo zvol `Build → Build App Bundle(s) / APK(s) → Build APK(s)`. APK najdeš v `app/build/outputs/apk/debug/`, stačí ho poslat do telefonu a nainstalovat.

Pokud Studio nabídne aktualizaci AGP/Gradle, můžeš ji klidně přijmout.

## Když se něco rozbije
Prehraj.to nemá API, takže appka čte jejich web. Když ho předělají:
- **Hledání nic nenajde**: uprav `PrehrajClient.kt`, hlavně regex `videoPath` (tvar URL videa) a URL hledání `/hledej/...`, stránkování `?vp-page=`.
- **Video se pouští jen přes web (záložní režim)**: uprav JavaScript v `VideoResolver.kt`, který hledá `<video>` / `sources` ve stránce.
