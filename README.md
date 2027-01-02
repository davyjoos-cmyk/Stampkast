# Stampkast

Drumcomputer, sampler en groovebox. Dezelfde pagina draait in de browser en als Android-app.

## App installeren

1. Open **Releases** en download `stampkast.apk` op je gsm.
2. Open het bestand en sta installeren uit deze bron toe als Android dat vraagt.
3. Is er een nieuwe versie, dan meldt de app dat bovenaan. Tik op **Werk bij**. Je beats blijven staan.

De app werkt zonder internet. Alleen de updateknop en Claude gebruiken het. Bestanden die je bewaart, komen in `Download/Stampkast`.

Bij **Bewaren** kun je een automatische reservekopie aanzetten. De app bewaart dan elke dag alles in een map die je zelf kiest en houdt de laatste vijf kopieën.

De stem uit tekst komt van de spraakmotor van Android. De webversie op claude.ai gebruikt een eigen robotstem (meSpeak, GPL), die niet in deze repository of in de apk zit.

## Gsm en tablet

Dezelfde apk werkt op een gsm en op een tablet, staand en liggend. Zo blijven ze gelijk:

1. Op het eerste toestel: **Bewaren**, **Nieuw gedeeld bestand**. Zet het in een map van je Google Drive.
2. Op het tweede toestel: **Bewaren**, **Bestaand bestand**, en tik op datzelfde bestand.

Beats, kits, samples, eigen klanken, personages, hoorspelen, de setlijst en het feestpaneel gaan mee. De nieuwste versie van elk ding wint, en wat je wist, verdwijnt op beide toestellen. De Claude-sleutel, Suno-nummers, feestmuziek en instellingen blijven per toestel. De app kijkt bij het openen, na een wijziging en af en toe zolang ze open staat. Op mobiele data wacht ze op wifi als het bestand groter is dan 5 MB.

Het is één bestand en geen map, omdat de Drive-app andere apps geen hele map laat kiezen. Android vraagt of je het bestand kiest, dus de app kan niet bij de rest van je Drive. De code staat in `Share.java` (lezen en schrijven) en in de pagina (samenvoegen).

## Hoorspel

- **Natuurlijke stemmen** (alleen in de apk): tien stemmen die op het toestel zelf werken. Je haalt ze een keer op bij Feest en spel, Hoorspel: 145 MB. Daarna is geen internet nodig. Elk personage krijgt een eigen stem.
- **Achtergronden** zonder hoorbare lus: regen, onweer, storm, wind, zee, haardvuur, krekels, nacht, bos, boerderij, stad, trein, tractor, kelder, spookhuis en applaus. Elk ander geluid mag ook.
- **Ruimtes**: `[ruimte: kerk]` bepaalt de galm. De achtergrond zakt vanzelf als er iemand praat.

De stemmen komen van Supertonic 3 (Supertone Inc.), omgezet door sherpa-onnx. Het model valt onder de [OpenRAIL-M-licentie](https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE). Die vraagt onder meer dat je erbij zegt dat de stem door een computer gemaakt is als je iets deelt, en dat je er geen echte personen mee nabootst. Het model staat niet in deze repository: de app haalt het van Hugging Face, op een vaste versie, en kijkt elk bestand na.

## 3D-stijl

De toetsen, het podium en de lichtshow zijn echte 3D, getekend met eigen shaders (WebGL 2), zonder losse modellen of texturen. Kies bij Bewaren, onder Stijl:

- **3D**: tot 60 beelden per seconde. Dit is de standaard.
- **3D, zuinig met de batterij**: 30 beelden, minder scherp.
- **Gewoon**: het platte uiterlijk van voorheen.

Het beeld staat stil als er niets gebeurt. Haalt het toestel het tempo niet, dan gaat eerst de scherpte omlaag en daarna het aantal beelden. Werkt WebGL 2 niet, of loopt het vast, dan zet de app zelf de gewone stijl aan.

De toetsen worden precies op de plaats van de gewone knoppen getekend. De knoppen zelf blijven dus gewone knoppen, met hun tekst en bediening.

## Claude

Bij **Feest en spel**, **Claude** kun je hoorspelen, beats, liedjesteksten en soundbanks laten schrijven. Je hebt een eigen API-sleutel met tegoed nodig van platform.claude.com.

- Je vult de sleutel in de app in. Zet hem nooit in deze repository.
- Hij staat versleuteld op het toestel (Android Keystore), gaat alleen naar `api.anthropic.com` en gaat niet mee in reservekopieën.
- De webpagina in de app krijgt de sleutel niet te zien. `Claude.java` stuurt de vragen.

## Hoe het werkt

| Map | Wat |
| --- | --- |
| `web/index.html` | De hele Stampkast-pagina. Dit bestand pas je aan. |
| `web/geluiden.js` | Echte opnames voor de soundbanks, allemaal vrij van rechten. Zie `docs/GELUIDEN.md`. |
| `web/app-shim.js` | Koppelt de pagina aan Android: bewaren, delen, updates, terugknop. |
| `docs/TODO.md` | Wat klaar is en wat nog moet. |
| `android/` | De app die de pagina toont. |
| `tools/build_www.py` | Maakt de pagina klaar voor gebruik zonder internet. |
| `tools/smoke.*` | Test de app in een emulator. |

Bij elke push naar `main` bouwt GitHub Actions de apk, test ze in een emulator en maakt dan een release.

## Sleutel

Elke versie wordt met dezelfde sleutel ondertekend, anders kan ze niet over de vorige geïnstalleerd worden.
De eerste build maakt die sleutel zelf en bewaart hem bij **Releases** in het concept "Sleutel".

- Publiceer of verwijder dat concept niet. Als concept is het alleen zichtbaar voor de eigenaar.
- Download beide bestanden een keer als reservekopie.
- Liever geheimen? Zet `STAMP_KS_B64` (het bestand als base64) en `STAMP_KS_PASS` bij Settings, Secrets and variables, Actions. Die gaan voor.

## Licenties van onderdelen

Lettertypes Figtree en Dela Gothic One (SIL OFL, zie `web/fonts`), MP3-omzetter lamejs (zie `web/lib`). Spraakmotor sherpa-onnx (Apache 2.0) met ONNX Runtime (MIT).
