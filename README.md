# SquarePlayer (dříve Hudební čtverec)

Nativní hudební přehrávač pro Android inspirovaný funkcí „Music Square“ – skladby se rozmístí do barevného čtverce podle nálady a jedním dotykem pustíte hudbu, která se k ní hodí.

## Instalace (pro přátele)

1. V telefonu s Androidem otevřete stránku **[nejnovějšího vydání](https://github.com/Ladirp/MusicSquare/releases/tag/Latest%26Greatest)**.
2. V části *Assets* klepněte na soubor **SquarePlayer-….apk** a stáhněte ho.
3. Otevřete stažený soubor. Telefon se zeptá, zda povolit instalaci neznámých aplikací pro prohlížeč (nebo Soubory) – povolte a klepněte na **Instalovat**.
4. Po spuštění povolte přístup k hudbě. Aplikace si skladby jednou zanalyzuje (u velké knihovny to chvíli trvá, můžete mezitím poslouchat).
5. Novější verze aplikace sama nabídne při otevření.

Aplikace je zdarma, bez reklam a nic o vás nesbírá – viz [zásady ochrany soukromí](PRIVACY.md). Vyžaduje Android 10 nebo novější (64bitový telefon).

### Install (English)

1. On your Android phone open the **[latest release](https://github.com/Ladirp/MusicSquare/releases/tag/Latest%26Greatest)** page.
2. Under *Assets* tap **SquarePlayer-….apk** to download it.
3. Open the downloaded file. Allow installing unknown apps for your browser (or Files) when asked, then tap **Install**.
4. On first start allow access to music. The app analyses your tracks once (a large library takes a while, you can listen meanwhile).
5. The app offers newer versions by itself when you open it.

Free, no ads, collects nothing – see the [privacy policy](PRIVACY.md). Requires Android 10 or newer (64-bit phone).

## Funkce

- **Hudba z NAS** – v Knihovně záložka *NAS*: připojení ke sdílené složce v síti (SMB 2/3: Synology, QNAP, router s diskem, Windows), procházení složek a přehrávání přímo ze sítě. Heslo se ukládá zašifrovaně (Android Keystore). **Home Assistant:** zapněte doplněk *Samba share* a jako sdílenou složku zadejte `media`.
- **Internetová rádia** – nejposlouchanější stanice vaší země, hledání podle názvu nebo stylu, oblíbené stanice.
- **Žánry** – z tagů souborů, případně odhadem ze zvuku (rock, elektronická, hip-hop, klasická, jazz).
- **Čeština a angličtina** – podle jazyka telefonu.
- **Dva čtverce** – Nálada a Charakter (rychlá/pomalá × jemná/tvrdá); interaktivní mřížka 6×6 (Jetpack Compose Canvas) s rohy *Vzrušující*, *Radostná*, *Vášnivá*, *Klidná*, zářícími body vaší knihovny a jemnou haptickou odezvou. Klepnutí nebo tažení vytvoří frontu seřazenou podle euklidovské vzdálenosti.
- **Lokální DSP analýza** – z každé skladby se dekóduje 15 s PCM (MediaExtractor + MediaCodec) a spočítá se:
  - tempo (BPM) autokorelací obálky nástupů (spectral flux),
  - RMS energie a dynamika,
  - spektrální centroid (FFT), zero‑crossing rate a podíl basů.
  Výsledné souřadnice X/Y (−1…1) se ukládají do Room databáze. Analýza běží na pozadí přes WorkManager a pokračuje tam, kde skončila.
- **Přehrávač** – AndroidX Media3 ExoPlayer + FFmpeg dekodér (Jellyfin `media3-ffmpeg-decoder`), WMA přes LibVLC, `MediaLibraryService` pro přehrávání na pozadí, ovládání na zamčené obrazovce, Bluetooth metadata a Android Auto.
- **Ekvalizér** – 10 pásem (31 Hz – 16 kHz) přes `DynamicsProcessing` s limiterem (záložně systémový `Equalizer`), křivka frekvenční odezvy, knoflíky *Zvýraznění basů* a *Prostorový zvuk*, vestavěné předvolby a vlastní předvolby (uložit / přejmenovat / smazat) v DataStore.
- **Automatické sestavení APK** – GitHub Actions při každém pushu do `main` nebo tagu `v*`.

## Pozvánka pro přátele

Tlačítko **Pozvat** (na obrazovce čtverce a v knihovně) otevře systémové sdílení se zprávou a odkazem na stránku vydání `Latest&Greatest`. Odkaz se při sestavení v GitHub Actions odvodí z názvu repozitáře. Aby fungoval i ostatním, musí být repozitář **veřejný**.

**Automatické aktualizace:** při otevření aplikace se zkontroluje vydání `Latest&Greatest` na GitHubu. Je-li tam novější sestavení (vyšší `versionCode` uvedený v poznámkách k vydání), aplikace nabídne stažení a instalaci. Při první instalaci aktualizace je potřeba povolit „Instalovat neznámé aplikace“ pro SquarePlayer.

## Podporované formáty

| Formát | Stav |
|---|---|
| MP3, AAC/M4A, FLAC, OGG/Vorbis, OPUS, WAV | ✅ |
| ALAC (v M4A) | ✅ (FFmpeg dekodér) |
| AIFF | ⚠️ záleží na verzi Media3 a zařízení – nemusí jít přehrát |
| WMA | ✅ přes LibVLC: při prvním přehrání se soubor převede na WAV do mezipaměti (max. 1,5 GB), pak hraje přes ExoPlayer včetně ekvalizéru; z NAS se soubor nejdřív stáhne |
| APE | ❌ nepodporováno |

## Struktura projektu

```
app/src/main/java/cz/musicsquare/
├── MainActivity.kt, MusicSquareApp.kt, AppContainer.kt
├── audio/        AudioEffectsManager (EQ, basy, prostorový zvuk)
├── compat/       WmaTranscoder (WMA → WAV přes LibVLC)
├── data/         Room (TrackEntity, TrackDao, AppDatabase), TrackRepository, DataStore předvolby
├── playback/     PlaybackService (MediaLibraryService), PlayerConnection (MediaController)
├── radio/        RadioBrowserApi (katalog radio-browser.info), RadioRepository (oblíbené stanice)
├── scan/         MediaStore skener, PCM dekodér, FFT, extrakce rysů, MoodMapper, WorkManager worker
└── ui/           Compose obrazovky: čtverec, knihovna, rádia, ekvalizér, přehrávač
```

## Sestavení

- **V cloudu (doporučeno):** stačí pushnout do GitHubu – viz `.github/workflows/build-apk.yml`. APK najdete v sekci **Releases** (vydání „Latest&Greatest“) nebo v **Actions → běh → Artifacts**.
- **Lokálně:** otevřete složku v Android Studiu (Ladybug nebo novější) a spusťte `Run`, případně `gradlew.bat assembleRelease`.

### Podpis a aktualizace

APK je podepsané stabilním klíčem `app/ci-debug.keystore`, takže každou novou verzi lze nainstalovat přes starou bez odinstalace. Pro veřejné šíření si vytvořte vlastní klíč a uložte ho do GitHub Secrets:

| Secret | Obsah |
|---|---|
| `SIGNING_KEYSTORE_BASE64` | soubor `.jks` zakódovaný v Base64 |
| `SIGNING_STORE_PASSWORD` | heslo úložiště |
| `SIGNING_KEY_ALIAS` | alias klíče |
| `SIGNING_KEY_PASSWORD` | heslo klíče |

> Pozor: po změně klíče je nutné starou aplikaci jednou odinstalovat.

### Nové vydání s číslem verze

```
git tag v1.0.1
git push origin v1.0.1
```

GitHub pak vytvoří vydání **v1.0.1** s přiloženým APK.

## Rozpoznávání žánrů

Hrubý žánr (Rock a metal, Elektronická, Hip-hop a rap, Klasická, Jazz, Pop) se bere přednostně z tagu souboru. Bez tagu ho odhadne model **YAMNet** (Google, licence Apache 2.0, `app/src/main/assets/yamnet.tflite`) přímo v telefonu; Pop se ze zvuku neodhaduje, protože je nespolehlivý. Nejisté skladby zůstanou „Neurčeno“.
