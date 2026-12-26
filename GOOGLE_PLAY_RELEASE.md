# SquarePlayer – Příprava pro vydání na Google Play

Tento dokument obsahuje kompletní postup a kontrolní seznam pro publikaci aplikace **SquarePlayer** (`cz.musicsquare`) v Google Play Console.

## 1. Co už je v projektu připraveno
- **Odstraněna riziková oprávnění** pro Google Play:
  - `REQUEST_INSTALL_PACKAGES` odstraněno (aktualizace bude zajišťovat Google Play).
  - `USE_EXACT_ALARM` je jen ve verzi z GitHubu; verze pro Play používá `SCHEDULE_EXACT_ALARM` s bezpečným fallbackem v `AlarmScheduler.kt`.
- **Vícejazyčnost (14 světových jazyků)** + `res/xml/locales_config.xml` (Android 13+ přepínání jazyka přímo v nastavení systému):
  - `en` (výchozí), `cs`, `de`, `es`, `fr`, `it`, `pt`, `pl`, `ru`, `zh-CN`, `ja`, `ko`, `ar`, `hi`.
  - `bundle { language { enableSplit = false } }` zachovává všechny jazyky i pro offline přepínání.
- **Sekce „Podpořit vývojáře“** v Nastavení (`SupportCard` + `SupportDialog`):
  - Dobrovolný příspěvek přes externí `https://` odkaz (bez odemykání placených funkcí – plně odděleno od funkcí aplikace).
  - Rychlé sdílení aplikace (`Pozvat přítele`) a odkaz na hodnocení v Google Play.
- **Odkaz na zásady ochrany soukromí** přímo v Nastavení (`BuildConfig.PRIVACY_URL`).
- **Zabezpečené `BuildConfig` proměnné** s escapováním a kontrolou `https://` schématu.
- **ProGuard / R8 pravidla** (`app/proguard-rules.pro`) pro release sestavení (Room, WorkManager, FFmpeg, LibVLC, TFLite, smbj).
- **Adaptivní ikona** (`res/mipmap-anydpi-v26/ic_launcher.xml`).

## 2. Nastavení odkazu pro finanční dary (`DONATE_URL`)
Aplikace **neobsahuje** žádnou vymyšlenou platební adresu. Před sestavením release balíčku si vytvořte účet např. na **Buy Me a Coffee**, **Ko-fi**, **GitHub Sponsors** nebo **PayPal.me** a nastavte proměnnou prostředí při sestavení:

```bash
export DONATE_URL="https://ko-fi.com/VAS_UCET"
```

> **Důležité k pravidlům Google Play (Payments policy):**
> Externí odkaz na dobrovolný dar nesmí odemykat žádné digitální funkce, obsah ani výhody v aplikaci. Pokud byste v budoucnu chtěli prodávat prémiové funkce nebo zobrazovat výběr částky přímo přes nativní platební okno Google Play, je nutné napojit **Google Play Billing Library** a založit spotřební produkty (consumable in-app products) v Google Play Console.

## 3. Vygenerování vlastního podpisového klíče (Upload Key)
Google Play **vyžaduje** podepsaný balíček **AAB** (Android App Bundle), podepsaný vaším soukromým klíčem (nikdy ne `debug.keystore` ani `ci-debug.keystore`):

```bash
keytool -genkeypair -v \
  -keystore squareplayer-upload.jks \
  -alias squareplayer \
  -keyalg RSA -keysize 2048 -validity 10000
```

Soubor `squareplayer-upload.jks` a hesla **pečlivě zálohujte mimo Git**!

## 4. Sestavení produkčního AAB pro Google Play
```bash
export SIGNING_KEYSTORE_PATH="/cesta/k/squareplayer-upload.jks"
export SIGNING_STORE_PASSWORD="VASE_HESLO_ULOZISTE"
export SIGNING_KEY_ALIAS="squareplayer"
export SIGNING_KEY_PASSWORD="VASE_HESLO_KLICE"
export APP_VERSION_NAME="1.0.0"
export GITHUB_RUN_NUMBER="1"
export DONATE_URL="https://ko-fi.com/VAS_UCET"
export PRIVACY_URL="https://github.com/Ladirp/MusicSquare/blob/main/PRIVACY.md"

./gradlew :app:bundlePlayRelease
```

Výsledný soubor pro nahrání do Google Play Console bude:
`app/build/outputs/bundle/playRelease/app-play-release.aab`

*(Poznámka: `applicationId` je nastaven na `cz.musicsquare`. Pokud již máte na Google Play jiné ID, upravte ho před prvním vydáním v `app/build.gradle.kts`.)*

## 5. Kontrolní seznam v Google Play Console
1. **Zásady ochrany soukromí (Privacy Policy):** uveďte veřejné URL na `PRIVACY.md` (např. GitHub Pages nebo GitHub blob URL).
2. **Zabezpečení dat (Data safety):** deklarujte, že aplikace nesbírá osobní údaje (rádia volají anonymně veřejný katalog `radio-browser.info`, hudba a analýza zůstávají v zařízení).
3. **Vysvětlení oprávnění (Permissions declarations):**
   - `READ_MEDIA_AUDIO`: přehrávání lokální hudební knihovny uživatele (základní funkce).
   - `FOREGROUND_SERVICE_MEDIA_PLAYBACK`: přehrávání hudby na pozadí.
   - `SCHEDULE_EXACT_ALARM`: volitelný hudební budík (aplikace funguje i bez něj přes fallback).
   - `USE_FULL_SCREEN_INTENT`: obrazovka zvonění budíku na zamčeném displeji.
   - `NEARBY_WIFI_DEVICES` / `BLUETOOTH_*`: přímý offline přenos skladeb mezi dvěma zařízeními se SquarePlayerem.
   - `usesCleartextTraffic="true"`: nezbytné pro veřejné HTTP proudy internetových rádií (zdůvodněte v případě dotazu review týmu).
4. **Grafické podklady do obchodu:**
   - Ikona aplikace: 512 × 512 px (PNG).
   - Hlavní grafika (Feature graphic): 1024 × 500 px.
   - Snímky obrazovky (min. 2 pro telefon, doporučeno 4–8: Čtverec Nálada, Knihovna, Přehrávač, Ekvalizér, Rádia).
5. **Texty v obchodě (Store listing):**
   - Název (max. 30 znaků): `SquarePlayer`
   - Krátký popis (max. 80 znaků): `Music player with mood square, equalizer, internet radio & NAS streaming.`
   - Lokalizované popisky přidejte pro klíčové jazyky (en, cs, de, es, fr, ...).
6. **Testování:** nahrajte první AAB do **Interního testování** (Internal testing) a otestujte na reálném zařízení. Pro nové osobní vývojářské účty Google vyžaduje uzavřené testování (12 testerů po dobu 14 dní) před produkčním vydáním.
