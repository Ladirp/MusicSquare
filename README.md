# SquarePlayer (dříve Hudební čtverec)

Nativní hudební přehrávač pro Android inspirovaný funkcí „Music Square“ – skladby se rozmístí do barevného čtverce podle nálady a jedním dotykem pustíte hudbu, která se k ní hodí.

## Funkce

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
| WMA | ✅ přes LibVLC: při prvním přehrání se soubor převede na WAV do mezipaměti (max. 1,5 GB), pak hraje přes ExoPlayer včetně ekvalizéru |
| APE | ❌ nepodporováno |

## Struktura projektu

```
app/src/main/java/cz/musicsquare/
├── MainActivity.kt, MusicSquareApp.kt, AppContainer.kt
├── audio/        AudioEffectsManager (EQ, basy, prostorový zvuk)
├── compat/       WmaTranscoder (WMA → WAV přes LibVLC)
├── data/         Room (TrackEntity, TrackDao, AppDatabase), TrackRepository, DataStore předvolby
├── playback/     PlaybackService (MediaLibraryService), PlayerConnection (MediaController)
├── scan/         MediaStore skener, PCM dekodér, FFT, extrakce rysů, MoodMapper, WorkManager worker
└── ui/           Compose obrazovky: čtverec, knihovna, ekvalizér, přehrávač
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
