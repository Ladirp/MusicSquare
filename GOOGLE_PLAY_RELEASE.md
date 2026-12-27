# SquarePlayer – Příprava pro vydání na Google Play

Tento dokument obsahuje kompletní postup a kontrolní seznam pro publikaci aplikace **SquarePlayer** (`cz.musicsquare`) v Google Play Console.

## 1. Co už je v projektu připraveno
- **Odstraněna riziková oprávnění** pro Google Play:
  - `REQUEST_INSTALL_PACKAGES` odstraněno (aktualizace bude zajišťovat Google Play).
  - `USE_EXACT_ALARM` je jen ve verzi z GitHubu; verze pro Play používá `SCHEDULE_EXACT_ALARM` s bezpečným fallbackem v `AlarmScheduler.kt`.
- **Vícejazyčnost (14 světových jazyků)** + `res/xml/locales_config.xml` (Android 13+ přepínání jazyka přímo v nastavení systému):
  - `en` (výchozí), `cs`, `de`, `es`, `fr`, `it`, `pt`, `pl`, `ru`, `zh-CN`, `ja`, `ko`, `ar`, `hi`.
  - `bundle { language { enableSplit = false } }` zachovává všechny jazyky i pro offline přepínání.
- **Sekce „Podpořit vývojáře“** v Nastavení (`SupportDeveloperCard` + `SupportDialog`):
  - Dobrovolné příspěvky **výhradně přes Google Play Billing Library 8** (`com.android.billingclient:billing-ktx:8.0.0`), bez jakýchkoli externích platebních odkazů (100 % v souladu se zásadami plateb Google Play).
  - Rychlé sdílení aplikace (`Pozvat přítele`) a odkaz na hodnocení v Google Play.
- **Odkaz na zásady ochrany soukromí** přímo v Nastavení (`BuildConfig.PRIVACY_URL`).
- **Zabezpečené `BuildConfig` proměnné** s escapováním a kontrolou `https://` schématu.
- **ProGuard / R8 pravidla** (`app/proguard-rules.pro`) pro release sestavení (Room, WorkManager, FFmpeg, LibVLC, TFLite, smbj).
- **Adaptivní ikona** (`res/mipmap-anydpi-v26/ic_launcher.xml`).

## 2. Nastavení dobrovolných příspěvků v Google Play Console
V aplikaci nejsou žádné externí odkazy na dary. V **Google Play Console → Zpeněžení s Play → Produkty → Produkty v aplikaci** vytvořte a aktivujte tyto tři **jednorázové (spotřební) produkty**:

- `support_tip_150` — doporučená cena **150 Kč**
- `support_tip_250` — doporučená cena **250 Kč**
- `support_tip_500` — doporučená cena **500 Kč**

Aplikace automaticky zobrazí lokalizovanou cenu přímo z Google Play a po dokončení platby nákup spotřebuje (`consumeAsync`), takže uživatel může přispět i opakovaně. Dokud produkty v Google Play Console nejsou aktivní, dialog zobrazí informaci, že příspěvky přes Google Play ještě nejsou spuštěné.

## 3. Podpisový klíč
Google Play přijme jen **podepsaný** balíček AAB. Nepodepsaný odmítne chybou 403 „All uploaded bundles must be signed“ (není to problém oprávnění v Play Console). Klíč z repozitáře (`ci-debug.keystore`) je veřejný a slouží jen pro APK na GitHubu.

První přijaté nahrání určí, jakým klíčem musí být podepsané i všechny další verze. Zvolte proto jednu cestu a u ní zůstaňte.

### Cesta A: vlastní klíč a balíček z GitHubu
V repozitáři otevřete **Settings → Secrets and variables → Actions** a vytvořte:

- `SIGNING_KEYSTORE_BASE64` (soubor s klíčem převedený na base64)
- `SIGNING_STORE_PASSWORD`
- `SIGNING_KEY_ALIAS`
- `SIGNING_KEY_PASSWORD`

Klíč ani hesla nikdy nedávejte do Gitu a zálohujte je. APK pro přátele zůstává podepsané původním klíčem, takže se jim aplikace aktualizuje dál bez přeinstalace.

### Cesta B: Google AI Studio
AI Studio používá vlastní klíč, který nejde stáhnout, a sestavení si ho načte z proměnných `KEYSTORE_PATH`, `STORE_PASSWORD` a `KEY_PASSWORD`. Nahrává jen do interního testování.

## 4. Balíček pro Google Play
**Z GitHubu (cesta A):** po každém sloučení do `main` otevřete **Actions → poslední běh „Sestavení APK“ → Artifacts** a stáhněte `SquarePlayer-…-google-play`. V ZIPu je `app-release.aab`, který nahrajete v Play Console. Číslo verze (`versionCode`) se zvyšuje samo.

**Na vlastním počítači:** nastavte `SIGNING_KEYSTORE_PATH`, `SIGNING_STORE_PASSWORD`, `SIGNING_KEY_ALIAS`, `SIGNING_KEY_PASSWORD` a spusťte `./gradlew :app:bundleRelease`. Výsledek je v `app/build/outputs/bundle/release/app-release.aab`. Bez klíče sestavení skončí chybou.

**V AI Studiu nebo na počítači** před každým dalším nahráním zvyšte `versionCode` v `app/build.gradle.kts`, Google Play stejné číslo podruhé nepřijme.

**Neměňte** `applicationId` ani `namespace` (`cz.musicsquare`). Nepřidávejte ani `productFlavors`: AI Studio čeká jediný soubor `app-release.aab`.

Požadavky Google Play: `targetSdk` 36 (od 31. 8. 2026) a podpora 16KB stránek paměti u nativních knihoven (od 1. 2. 2027). Knihovny a podpis kontroluje sestavení na GitHubu samo.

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
