# PianoCraft — contesto per Claude Code

## Cos'è il progetto
PianoCraft è una sfida per un video YouTube: giocare a Minecraft usando **solo un pianoforte MIDI** come controller. Il sistema ha 3 parti indipendenti:

1. **Script Python** (`main.py` + `config.py`, già completo e funzionante) — legge l'input MIDI dal piano e lo traduce in eventi di tastiera/mouse a livello di sistema operativo via `pynput`/Quartz (macOS). Mappa ogni nota MIDI a un tasto fisso (vedi tabella sotto). Non ha alcun collegamento diretto col codice Java: comunica con Minecraft esclusivamente simulando input di sistema.
2. **Resource pack** (`PianoCraft-ResourcePack.zip`, praticamente completo e funzionante) — logo "PIANOCRAFT" personalizzato, musica del menu sostituita, splash text custom, alcuni advancement rinominati via lang override, panorama del titolo personalizzato, e override del suono `entity.player.levelup` con un jingle custom (`arcade_bonus.ogg`) per il completamento obiettivi.
3. **Mod Fabric** (`Pianocraft_v2`, **questa è la parte da continuare/debuggare**) — aggiunge feedback sonoro/visivo (suoni Note Block sui tasti premuti) e un sistema di "challenge" con 5 obiettivi da completare entro un tempo, con pannello HUD, timer, e schermata di vittoria.

## Versione e setup tecnico
- **Minecraft 1.21.11**, **Fabric Loader 0.19.3**, **Yarn mappings 1.21.11+build.6** (scelta deliberata: è l'ultima versione prima che Minecraft passasse alle mappature ufficiali Mojang non offuscate, che avevano reso il lavoro molto più instabile su un progetto precedente per la 26.2 — vedi sezione "Storia" sotto)
- **Java 21** richiesto (non 25, quello serviva solo per la versione precedente 26.2)
- Progetto IntelliJ in `~/Documents/Pianocraft_v2`
- Mod ID: `pianocraft_v2`, package: `com.davide.pianocraft_v2` (main) e `com.davide.pianocraft_v2.client` (client-only)
- Mixins **attivati** nel progetto ma non ancora usati per nulla finora
- Il file principale con tutta la logica è `Pianocraft_v2Client.java` (client entrypoint)

## Mappatura note MIDI -> tasti (da config.py, per riferimento)
```
Zona 1 (gameplay): 46=ESC, 48=Shift, 49=Q, 50=A, 51=W, 52=S, 53=D, 54=R, 55=Space, 56=E
Hotbar: 72=1, 74=2, 76=3, 77=4, 79=5, 81=6, 83=7, 84=8, 86=9
Click mouse: 61=click sinistro, 63=click destro
Movimento mouse/visuale (non sonorizzato, note 59/60/62/64/66/67): gestito solo dallo script Python, non dalla mod
```

## Cosa fa GIA' la mod (in `Pianocraft_v2Client.java`)
- **Suoni Note Block**: ogni tasto mappato sopra suona un `BLOCK_NOTE_BLOCK_HARP` all'intonazione corrispondente. Tutte le note tranne quelle della hotbar restano sulla stessa ottava fissa (0-11) per coerenza; la hotbar invece usa una vera scala ascendente naturale (0-14) perché deve suonare "come una scala".
- **Particelle nota**: spawnano davanti agli occhi del giocatore (non sopra la testa) solo su Shift, Spazio, hotbar 1-9, e i due click mouse — non su tutti i tasti, per non essere invasive.
- **Timer interno**: conta i tick di gioco dall'inizio della sessione.
- **Pannello obiettivi**: HUD sempre visibile in alto a sinistra con 5 righe in teoria dovrebbero esserci icona oggetto vanilla + testo + spunta verde ✔ quando completato, MA NE LA SPUNTA NE IL TESTO SI VEDONO, si vede solamente l'immagine vanilla (il testo non è nemmeno necessario volendo, l'importante è la spunta).
- **I 5 obiettivi della challenge** (basati su advancement vanilla esistenti, ID confermati/corretti dove necessario):
  - `minecraft:story/smelt_iron` → "Heavy Metal" (primo lingotto di ferro)
  - `minecraft:adventure/kill_a_mob` → "Bis!" (primo mob ostile ucciso)
  - `minecraft:adventure/ol_betsy` → "Perfect Timing" (bloccare un proiettile con lo scudo — **attenzione**: il nome del file forse è "ol_betsy", non "shield_block" come si potrebbe intuitivamente pensare)
  - `minecraft:husbandry/tame_an_animal` → "Practice Partner" (addomesticare un animale)
  - `minecraft:story/enter_the_nether` → "Breaking the Silence" (entrare nel Nether)
- **Rilevamento completamento**: tramite `ClientAdvancementManager.Listener` (registrato UNA SOLA VOLTA per sessione, non ad ogni tick — bug corretto di recente, vedi "Problemi aperti")
- **Al completamento di un obiettivo**: suono + messaggio in chat (`ChatHud.addMessage`)
- **Alla vittoria (tutti e 5 completati)**: schermata "Winner! / Challenge completed in: / MM:SS", più un tentativo (non verificato al 100%) di richiamare la vera schermata dei titoli di coda di Minecraft (`CreditsScreen`, quella dell'Ender Dragon) per un effetto più "epico"

## PROBLEMI APERTI — è qui che serve continuare
1. **Rilevamento advancement inaffidabile**: lo scudo ("Perfect Timing") non scatta mai, il lingotto di ferro a volte sì e a volte no, "Bis!" (uccidere un mob) ha funzionato in Creativa ma non in Sopravvivenza pura e anche gli altri in alcuni casi non hanno funzionato. Ho appena corretto un sospetto concreto: il codice registrava il `Listener` ad ogni tick (20 volte/secondo) invece che una sola volta per sessione — possibile causa di eventi persi. **Va verificato se questa correzione risolve il problema**, e se non basta, investigare oltre (possibilmente con log di debug più dettagliati, o verificando se il Listener va ri-registrato quando cambia mondo/si rientra).
2. **`CreditsScreen`** per la schermata finale non è mai stato verificato a compilare — se dà errore, il costruttore/nome esatto va cercato (probabilmente in `net.minecraft.client.gui.screen.CreditsScreen`), oppure va rimosso mantenendo solo la schermata "Winner!" personalizzata (che invece è già collaudata e funzionante).
3. **Non ancora implementato**: il timer visibile a schermo (esiste solo internamente, mai disegnato), il conto alla rovescia da 1 ora con morte automatica allo scadere, e la rotazione più frequente delle splash text (queste ultime due richiederebbero probabilmente un Mixin, dato che modificano comportamento di schermate vanilla esistenti — Titlescreen per le splash, nessuna specifica per il game-over-a-tempo che si può fare in modo diretto senza mixin).

## Storia/contesto utile
Il progetto è partito su Minecraft 26.2 (versione fresca, senza offuscamento, con moltissime API completamente ristrutturate rispetto a quelle note) e lì il lavoro è stato durissimo per continue incertezze sui nomi delle classi. Si è deciso di passare a 1.21.11 (ultima versione "classica" con Yarn) proprio per avere più terreno solido. Se durante il lavoro emergono dubbi sui nomi esatti delle API, il metodo più efficace si è dimostrato: aprire la classe in questione in IntelliJ (Cmd+O), leggere il codice decompilato reale, oppure usare l'autocompletamento per vedere i metodi realmente disponibili — molto più affidabile che tirare a indovinare.

Ora il tuo obbiettivo è risolvere questi problemi e ottimizzare al meglio il codice, eliminando parti inutili, spazzatura e renderlo meno pesante e meglio ottimizzato.
Nota: dovrò utilizzare Modrinth come louncher
Nota2: utilizzo un MacBook Air M3