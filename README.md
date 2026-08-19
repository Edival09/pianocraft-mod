# PianoCraft (mod Fabric)

Mod Fabric per Minecraft che aggiunge feedback sonoro/visivo ai comandi del piano e trasforma la partita in una vera sfida a tempo con 5 obiettivi da completare.

Pensata per essere giocata insieme a **[pianocraft-controller](https://github.com/Edival09/pianocraft-controller)**: lo script Python che trasforma un pianoforte MIDI (testato con uno Yamaha P-35) in un controller per Minecraft. Consiglio di giocare usando anche quello script, altrimenti la mod da sola non riceve alcun input dal piano.

## Cosa fa

- **Suoni**: ogni tasto mappato (vedi tabella sotto) suona un Note Block all'intonazione corrispondente mentre giochi.
- **Particelle**: effetti visivi davanti al giocatore su Shift, Salto, hotbar 1-9 e i due click del mouse.
- **Pannello obiettivi (HUD)**: sempre visibile, mostra 5 obiettivi con relativa icona e spunta di completamento:
  - Heavy Metal — fondere il primo lingotto di ferro
  - Bis! — uccidere il primo mob ostile
  - Perfect Timing — bloccare un proiettile con lo scudo
  - Practice Partner — addomesticare un animale
  - Breaking the Silence — entrare nel Nether
- **Timer** della sessione e **schermata di vittoria** al completamento di tutti e 5 gli obiettivi.
- **Resource pack incluso** ([`resourcepack/PianoCraft-ResourcePack.zip`](resourcepack/PianoCraft-ResourcePack.zip)): logo, splash text e panorama del titolo personalizzati, oltre a una **colonna sonora del menu originale, composta da me** appositamente per questo progetto.

## Requisiti

- Minecraft **1.21.11**
- Fabric Loader **0.19.3**
- Fabric API **0.141.6+1.21.11**
- Java **21**

## Installazione

1. Installa [Fabric Loader](https://fabricmc.net/use/) per Minecraft 1.21.11.
2. Installa [Fabric API](https://modrinth.com/mod/fabric-api) nella cartella `mods`.
3. Metti il `.jar` compilato della mod nella cartella `mods`.
4. (Opzionale ma consigliato) Attiva [`resourcepack/PianoCraft-ResourcePack.zip`](resourcepack/PianoCraft-ResourcePack.zip) dal menu Resource Pack di Minecraft.
5. Collega il pianoforte MIDI e avvia **[pianocraft-controller](https://github.com/Edival09/pianocraft-controller)** per poter effettivamente giocare con i tasti del piano.

## Compilare da sorgente

```bash
./gradlew build
```

Il `.jar` compilato si trova poi in `build/libs/`. Per testare rapidamente in un ambiente di sviluppo:

```bash
./gradlew runClient
```

## Mappatura note MIDI -> azioni (via pianocraft-controller)

```
Zona 1 (gameplay): 46=ESC, 48=Shift, 49=Q, 50=A, 51=W, 52=S, 53=D, 54=R, 55=Space, 56=E
Zona 2 (visuale/click): 59-67=movimento telecamera, 61=click sinistro, 63=click destro
Zona 3 (hotbar): 72=1, 74=2, 76=3, 77=4, 79=5, 81=6, 83=7, 84=8, 86=9
```
