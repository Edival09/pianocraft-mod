package com.davide.pianocraft_v2.client;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.network.ClientAdvancementManager;
import net.minecraft.client.util.InputUtil;
import net.minecraft.advancement.AdvancementEntry;
import net.minecraft.advancement.AdvancementProgress;
import net.minecraft.advancement.PlacedAdvancement;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;

public class Pianocraft_v2Client implements ClientModInitializer {

    // ============================================================
    // MAPPATURA NOTE (identica a config.py)
    // ============================================================

    // Tasto GLFW -> nota MIDI (zona 1 + hotbar di config.py).
    private static final Map<Integer, Integer> KEY_TO_NOTE = new HashMap<>();
    static {
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_ESCAPE, 46);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_LEFT_SHIFT, 48);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_Q, 49);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_A, 50);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_W, 51);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_S, 52);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_D, 53);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_R, 54);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_SPACE, 55);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_E, 56);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_1, 72);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_2, 74);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_3, 76);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_4, 77);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_5, 79);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_6, 81);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_7, 83);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_8, 84);
        KEY_TO_NOTE.put(GLFW.GLFW_KEY_9, 86);
    }

    private static final Map<Integer, Integer> MOUSE_BUTTON_TO_NOTE = new HashMap<>();
    static {
        MOUSE_BUTTON_TO_NOTE.put(GLFW.GLFW_MOUSE_BUTTON_LEFT, 61);
        MOUSE_BUTTON_TO_NOTE.put(GLFW.GLFW_MOUSE_BUTTON_RIGHT, 63);
    }

    // Note MIDI della hotbar: qui vogliamo una vera scala ascendente
    // naturale, non la stessa classe di nota ripetuta - eccezione
    // rispetto al resto, che sta sempre sulla stessa ottava fissa.
    private static final Set<Integer> HOTBAR_NOTES = Set.of(72, 74, 76, 77, 79, 81, 83, 84, 86);

    // Tasti da tastiera che generano anche la particella (oltre al suono).
    private static final Set<Integer> KEYS_WITH_PARTICLE = Set.of(
            GLFW.GLFW_KEY_LEFT_SHIFT,
            GLFW.GLFW_KEY_SPACE,
            GLFW.GLFW_KEY_1, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_3,
            GLFW.GLFW_KEY_4, GLFW.GLFW_KEY_5, GLFW.GLFW_KEY_6,
            GLFW.GLFW_KEY_7, GLFW.GLFW_KEY_8, GLFW.GLFW_KEY_9
    );

    private final Map<Integer, Boolean> previousKeyState = new HashMap<>();
    private final Map<Integer, Boolean> previousMouseState = new HashMap<>();

    // ============================================================
    // TIMER / SCHERMATA FINALE
    // ============================================================

    // Conto alla rovescia: 59:59 (min:sec), come richiesto.
    private static final int COUNTDOWN_TOTAL_TICKS = (59 * 60 + 59) * 20;
    // Piccola pausa prima di mostrare la schermata finale, per non farla
    // scattare di scatto nello stesso istante dell'ultimo obiettivo.
    private static final int WIN_SCREEN_DELAY_TICKS = 10; // 0.5 secondi

    private boolean timerRunning = false;
    private boolean challengeWon = false;
    private boolean winScreenShown = false;
    private boolean deathTriggered = false;
    private boolean listenerRegistered = false;
    private boolean screenWasOpen = false;
    private int elapsedTicks = 0;
    private int finalElapsedTicks = 0;
    private int winScreenDelayRemaining = 0;

    // ============================================================
    // OBIETTIVI DELLA CHALLENGE
    // ============================================================

    private static class ChallengeGoal {
        final String advancementId;
        final String label;
        final Item icon;
        boolean completed = false;

        ChallengeGoal(String advancementId, String label, Item icon) {
            this.advancementId = advancementId;
            this.label = label;
            this.icon = icon;
        }
    }

    private final List<ChallengeGoal> challengeGoals = List.of(
            new ChallengeGoal("minecraft:story/smelt_iron", "Heavy Metal", Items.IRON_INGOT),
            new ChallengeGoal("minecraft:adventure/kill_a_mob", "Bis!", Items.IRON_SWORD),
            new ChallengeGoal("minecraft:story/deflect_arrow", "Perfect Timing", Items.SHIELD),
            new ChallengeGoal("minecraft:husbandry/tame_an_animal", "Practice Partner", Items.BONE),
            new ChallengeGoal("minecraft:story/enter_the_nether", "Breaking the Silence", Items.OBSIDIAN)
    );

    // Ascoltatore degli avanzamenti: il gioco ci avvisa quando il
    // progresso cambia, invece di controllare continuamente.
    // NOTA - PUNTO PIU' A RISCHIO DI TUTTO IL FILE: la forma esatta di
    // questa interfaccia (nomi dei 7 metodi richiesti) potrebbe non
    // essere esattamente questa. Se non compila, stessa tecnica usata
    // con successo l'ultima volta: apri la classe ClientAdvancementManager
    // (Cmd+O), guarda il codice decompilato dell'interfaccia "Listener"
    // e correggiamo i nomi.
    private final ClientAdvancementManager.Listener advancementListener = new ClientAdvancementManager.Listener() {
        @Override
        public void setProgress(PlacedAdvancement placedAdvancement, AdvancementProgress progress) {
            handleAdvancementProgress(placedAdvancement, progress);
        }

        @Override
        public void selectTab(@Nullable AdvancementEntry entry) {
        }

        @Override
        public void onRootAdded(PlacedAdvancement root) {
        }

        @Override
        public void onRootRemoved(PlacedAdvancement root) {
        }

        @Override
        public void onDependentAdded(PlacedAdvancement dependent) {
        }

        @Override
        public void onDependentRemoved(PlacedAdvancement dependent) {
        }

        @Override
        public void onClear() {
        }
    };

    // ============================================================
    // INIZIALIZZAZIONE
    // ============================================================

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);

        // La mod viene creata una volta sola all'avvio del gioco, non ad
        // ogni mondo: senza questo, timer e obiettivi di un mondo
        // precedente restavano "vivi" anche entrando in un mondo nuovo
        // nella stessa sessione di gioco. Il progresso del timer viene
        // salvato in un file dentro la cartella di salvataggio del mondo
        // stesso, cosi' rientrando nello STESSO mondo si riprende da dove
        // si era rimasti, mentre un mondo diverso (o mai giocato) parte
        // pulito da 59:59 (nessun file salvato per quel mondo).
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> loadOrResetChallengeState(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> saveChallengeState(client));

        // Comando client di debug per i test: /pianocraft_settimer <secondi>
        // porta il countdown a quanti secondi rimanenti vuoi, cosi' non
        // serve aspettare 59:59 per testare la morte a tempo scaduto. Non
        // tocca il server, non richiede i cheat attivi: e' solo un campo
        // interno della mod.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("pianocraft_settimer")
                    .then(ClientCommandManager.argument("secondiRimanenti", IntegerArgumentType.integer(0))
                            .executes(context -> {
                                int secondiRimanenti = IntegerArgumentType.getInteger(context, "secondiRimanenti");
                                elapsedTicks = Math.max(0, COUNTDOWN_TOTAL_TICKS - secondiRimanenti * 20);
                                context.getSource().sendFeedback(
                                        Text.literal("[PianoCraft] Timer impostato a " + secondiRimanenti + "s rimanenti"));
                                return 1;
                            })));
        });

        // Pannello obiettivi, sempre visibile in alto a destra (a sinistra
        // ci sta la webcam durante le live).
        HudRenderCallback.EVENT.register((context, tickDelta) -> {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.textRenderer == null || client.player == null) {
                return;
            }

            int iconTextGap = 20;
            int rightMargin = 8;
            int maxLabelWidth = 0;
            for (ChallengeGoal goal : challengeGoals) {
                maxLabelWidth = Math.max(maxLabelWidth, client.textRenderer.getWidth("✔ " + goal.label));
            }

            int x = client.getWindow().getScaledWidth() - rightMargin - iconTextGap - maxLabelWidth;
            int y = 8;
            int rowHeight = 18;

            for (ChallengeGoal goal : challengeGoals) {
                context.drawItem(new ItemStack(goal.icon), x, y);

                String text = (goal.completed ? "✔ " : "") + goal.label;
                int color = goal.completed ? 0xFF55FF55 : 0xFFFFFFFF;
                context.drawText(client.textRenderer, text, x + iconTextGap, y + 4, color, true);

                y += rowHeight;
            }
        });

        // Conto alla rovescia, sempre visibile in alto al centro.
        HudRenderCallback.EVENT.register((context, tickDelta) -> {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client.textRenderer == null || client.player == null || challengeWon) {
                return;
            }

            int remainingTicks = Math.max(0, COUNTDOWN_TOTAL_TICKS - elapsedTicks);
            int totalSeconds = remainingTicks / 20;
            int minutes = totalSeconds / 60;
            int seconds = totalSeconds % 60;
            String timeText = String.format("%02d:%02d", minutes, seconds);

            int color = totalSeconds <= 10 ? 0xFFFF5555 : 0xFFFFFFFF;
            int centerX = client.getWindow().getScaledWidth() / 2;
            int textWidth = client.textRenderer.getWidth(timeText);
            context.drawText(client.textRenderer, timeText, centerX - textWidth / 2, 8, color, true);
        });
    }

    // ============================================================
    // TICK PRINCIPALE
    // ============================================================

    private void onEndTick(MinecraftClient client) {
        if (client.player == null || client.getWindow() == null) {
            return;
        }
        long windowHandle = client.getWindow().getHandle();
        net.minecraft.client.util.Window window = client.getWindow();

        for (Map.Entry<Integer, Integer> entry : KEY_TO_NOTE.entrySet()) {
            int keyCode = entry.getKey();
            int midiNote = entry.getValue();
            boolean isDown = InputUtil.isKeyPressed(window, keyCode);
            boolean wasDown = previousKeyState.getOrDefault(keyCode, false);
            if (isDown && !wasDown) {
                playPianoNote(client, midiNote, KEYS_WITH_PARTICLE.contains(keyCode));
            }
            previousKeyState.put(keyCode, isDown);
        }

        for (Map.Entry<Integer, Integer> entry : MOUSE_BUTTON_TO_NOTE.entrySet()) {
            int button = entry.getKey();
            int midiNote = entry.getValue();
            boolean isDown = GLFW.glfwGetMouseButton(windowHandle, button) == GLFW.GLFW_PRESS;
            boolean wasDown = previousMouseState.getOrDefault(button, false);
            if (isDown && !wasDown) {
                playPianoNote(client, midiNote, true);
            }
            previousMouseState.put(button, isDown);
        }

        tickRunTimer(client);
        registerAdvancementListener(client);
        showWinScreenIfNeeded(client);

        // Salvataggio periodico di sicurezza (ogni 5 secondi): il
        // salvataggio "vero" avviene all'uscita dal mondo (DISCONNECT),
        // questo serve solo a non perdere troppo progresso in caso di
        // crash improvviso.
        if (timerRunning && elapsedTicks % 100 == 0) {
            saveChallengeState(client);
        }
    }

    // Apre la schermata finale al tick successivo al completamento
    // dell'ultimo obiettivo, invece che direttamente dentro
    // onGoalCompleted(). Quel metodo viene chiamato da dentro
    // setListener() dell'advancement handler mentre sta ancora
    // "riproducendo" lo stato di tutti gli obiettivi al listener: aprire
    // una Screen da li' dentro (soprattutto ora che ci ri-registriamo al
    // listener anche alla chiusura di qualunque schermata) rischiava di
    // rientrare nello stesso ciclo e riaprire la schermata in loop, con
    // conseguente schermo bloccato/opaco senza testo. Aprendola qui,
    // fuori da quello stack e con una guardia che scatta una sola volta,
    // il problema sparisce.
    private void showWinScreenIfNeeded(MinecraftClient client) {
        if (!challengeWon || winScreenShown) {
            return;
        }
        if (winScreenDelayRemaining > 0) {
            winScreenDelayRemaining--;
            return;
        }
        client.setScreen(new ChallengeCompleteScreen(finalElapsedTicks));
        winScreenShown = true;
    }

    // ============================================================
    // SUONI / PARTICELLE NOTE
    // ============================================================

    private void playPianoNote(MinecraftClient client, int midiNote, boolean spawnParticle) {
        int step;
        if (HOTBAR_NOTES.contains(midiNote)) {
            // Eccezione hotbar: scala ascendente naturale (0-14), non la
            // stessa classe di nota ripetuta.
            step = midiNote - 72;
        } else {
            // Tutto il resto: sempre la stessa ottava fissa (0-11).
            step = ((midiNote - 54) % 12 + 12) % 12;
        }

        float pitch = (float) Math.pow(2.0D, (step - 12) / 12.0D);

        client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HARP.value(), 1.0F, pitch);

        if (spawnParticle && client.world != null) {
            Vec3d eyePos = client.player.getEyePos();
            Vec3d look = client.player.getRotationVector();
            double spawnX = eyePos.x + look.x * 1.3D;
            double spawnY = eyePos.y + look.y * 1.3D;
            double spawnZ = eyePos.z + look.z * 1.3D;

            client.particleManager.addParticle(
                    ParticleTypes.NOTE,
                    spawnX, spawnY, spawnZ,
                    step / 24.0D, 0.0D, 0.0D
            );
        }
    }

    // ============================================================
    // TIMER / RILEVAMENTO NETHER
    // ============================================================

    private void tickRunTimer(MinecraftClient client) {
        if (client.world == null) {
            return;
        }

        if (!timerRunning && !challengeWon && !deathTriggered) {
            timerRunning = true;
        }

        // client.isPaused() e' vero col menu di pausa aperto (ESC) o con
        // "Pausa quando la finestra perde il focus" - in entrambi i casi
        // il countdown non deve avanzare.
        if (timerRunning && !challengeWon && !deathTriggered && !client.isPaused()) {
            elapsedTicks++;
            if (elapsedTicks >= COUNTDOWN_TOTAL_TICKS) {
                timerRunning = false;
                deathTriggered = true;
                killPlayerInstantly(client);
            }
        }
    }

    // Il countdown scade: uccide il giocatore per davvero. La mod ha solo
    // un entrypoint client, quindi non possiamo applicare danno
    // direttamente (verrebbe corretto dal server al tick successivo) - ci
    // agganciamo al server integrato locale (disponibile in singleplayer)
    // e usiamo il suo executor per farlo in modo thread-safe, esattamente
    // come fa il comando vanilla /kill.
    private void killPlayerInstantly(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        if (server == null || client.player == null) {
            return;
        }
        UUID playerId = client.player.getUuid();
        server.execute(() -> {
            ServerPlayerEntity serverPlayer = server.getPlayerManager().getPlayer(playerId);
            if (serverPlayer != null) {
                serverPlayer.kill(serverPlayer.getEntityWorld());
            }
        });
    }

    // Azzera tutto lo stato della challenge - usato quando non c'e' nessun
    // salvataggio precedente per il mondo (mondo nuovo o mai giocato con
    // la challenge attiva).
    private void resetChallengeState() {
        elapsedTicks = 0;
        finalElapsedTicks = 0;
        timerRunning = false;
        challengeWon = false;
        winScreenShown = false;
        deathTriggered = false;
        winScreenDelayRemaining = 0;
        listenerRegistered = false;
        screenWasOpen = false;
        for (ChallengeGoal goal : challengeGoals) {
            goal.completed = false;
        }
    }

    // File dentro la cartella di salvataggio del mondo stesso (non nella
    // cartella della mod): cosi' il progresso segue il mondo, non la
    // sessione di gioco. Solo il countdown va salvato/ripristinato - il
    // completamento dei 5 obiettivi si ricava gia' da solo dal vero
    // avanzamento di Minecraft (persistito da Minecraft stesso), tramite
    // il replay del Listener ad ogni ingresso nel mondo.
    private static final String CHALLENGE_STATE_FILENAME = "pianocraft_challenge.properties";

    private Path getChallengeStateFile(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        if (server == null) {
            return null; // niente mondo integrato (es. multiplayer): nessuna persistenza possibile
        }
        return server.getSavePath(WorldSavePath.ROOT).resolve(CHALLENGE_STATE_FILENAME);
    }

    // Chiamato ad ogni ingresso in un mondo: carica il progresso salvato
    // per QUEL mondo se esiste, altrimenti riparte pulito (mondo nuovo o
    // mai giocato).
    private void loadOrResetChallengeState(MinecraftClient client) {
        Path file = getChallengeStateFile(client);
        if (file == null || !Files.exists(file)) {
            resetChallengeState();
            return;
        }
        try (InputStream in = Files.newInputStream(file)) {
            Properties props = new Properties();
            props.load(in);
            elapsedTicks = Integer.parseInt(props.getProperty("elapsedTicks", "0"));
            finalElapsedTicks = Integer.parseInt(props.getProperty("finalElapsedTicks", "0"));
            challengeWon = Boolean.parseBoolean(props.getProperty("challengeWon", "false"));
            winScreenShown = Boolean.parseBoolean(props.getProperty("winScreenShown", "false"));
            deathTriggered = Boolean.parseBoolean(props.getProperty("deathTriggered", "false"));
            timerRunning = false; // riparte da solo al prossimo tick, se serve
            winScreenDelayRemaining = 0;
            listenerRegistered = false;
            screenWasOpen = false;
            for (ChallengeGoal goal : challengeGoals) {
                goal.completed = false; // ripristinati dal replay reale degli advancement
            }
        } catch (IOException | NumberFormatException e) {
            resetChallengeState();
        }
    }

    private void saveChallengeState(MinecraftClient client) {
        Path file = getChallengeStateFile(client);
        if (file == null) {
            return;
        }
        Properties props = new Properties();
        props.setProperty("elapsedTicks", String.valueOf(elapsedTicks));
        props.setProperty("finalElapsedTicks", String.valueOf(finalElapsedTicks));
        props.setProperty("challengeWon", String.valueOf(challengeWon));
        props.setProperty("winScreenShown", String.valueOf(winScreenShown));
        props.setProperty("deathTriggered", String.valueOf(deathTriggered));
        try (OutputStream out = Files.newOutputStream(file)) {
            props.store(out, "PianoCraft challenge state - non modificare a mano");
        } catch (IOException e) {
            // salvataggio best-effort: se fallisce si riprova al prossimo giro
        }
    }

    // Chiamato quando l'ultimo dei 5 obiettivi viene completato. Segna
    // solo lo stato: l'apertura vera e propria della schermata avviene
    // al tick successivo, vedi showWinScreenIfNeeded().
    private void triggerWin() {
        challengeWon = true;
        timerRunning = false;
        finalElapsedTicks = elapsedTicks;
        winScreenDelayRemaining = WIN_SCREEN_DELAY_TICKS;
    }

    // ============================================================
    // SCHERMATA FINALE
    // ============================================================

    private static class ChallengeCompleteScreen extends Screen {
        // Stesso sfondo "End Poem" vanilla e stesso logo "PIANOCRAFT" usato
        // nel resource pack per il menu principale - immagini fisse invece
        // di affidarci al rendering in-game, per evitare le complicazioni
        // viste con lo sfondo scuro trasparente.
        private static final Identifier BACKGROUND_TEXTURE =
                Identifier.of("pianocraft_v2", "textures/gui/win_background.png");
        private static final int BACKGROUND_TEXTURE_WIDTH = 854;
        private static final int BACKGROUND_TEXTURE_HEIGHT = 480;

        private static final Identifier TITLE_TEXTURE =
                Identifier.of("pianocraft_v2", "textures/gui/win_title.png");
        private static final int TITLE_TEXTURE_WIDTH = 1042;
        private static final int TITLE_TEXTURE_HEIGHT = 295;

        private final int finalTicks;

        private ChallengeCompleteScreen(int finalTicks) {
            super(Text.literal("PianoCraft"));
            this.finalTicks = finalTicks;
        }

        @Override
        public void render(DrawContext context, int mouseX, int mouseY, float delta) {
            context.drawTexture(RenderPipelines.GUI_TEXTURED, BACKGROUND_TEXTURE,
                    0, 0, 0.0F, 0.0F,
                    this.width, this.height,
                    BACKGROUND_TEXTURE_WIDTH, BACKGROUND_TEXTURE_HEIGHT,
                    BACKGROUND_TEXTURE_WIDTH, BACKGROUND_TEXTURE_HEIGHT,
                    0xFFFFFFFF);

            int totalSeconds = finalTicks / 20;
            int minutes = totalSeconds / 60;
            int seconds = totalSeconds % 60;
            String timeText = String.format("%02d:%02d", minutes, seconds);

            int centerX = this.width / 2;

            int titleWidth = Math.min(260, (int) (this.width * 0.7F));
            int titleHeight = titleWidth * TITLE_TEXTURE_HEIGHT / TITLE_TEXTURE_WIDTH;
            int y = this.height / 2 - 110;

            context.drawTexture(RenderPipelines.GUI_TEXTURED, TITLE_TEXTURE,
                    centerX - titleWidth / 2, y, 0.0F, 0.0F,
                    titleWidth, titleHeight,
                    TITLE_TEXTURE_WIDTH, TITLE_TEXTURE_HEIGHT,
                    TITLE_TEXTURE_WIDTH, TITLE_TEXTURE_HEIGHT,
                    0xFFFFFFFF);
            y += titleHeight + 20;

            // Palette ispirata all'End Poem: verde per le frasi "chiave",
            // ciano per il resto. drawText (non drawCenteredTextWithShadow,
            // mai testato con successo in questa schermata) con centratura
            // manuale, stesso identico metodo gia' collaudato nel pannello
            // obiettivi.
            y = drawCentered(context, "Challenge Complete!", centerX, y, 0xFF55FF55);
            y = drawCentered(context, "Final Time:", centerX, y + 6, 0xFF55DFFF);
            y = drawCentered(context, timeText, centerX, y + 2, 0xFF55FF55);
            drawCentered(context, "All objectives completed", centerX, y + 8, 0xFF55DFFF);
        }

        private int drawCentered(DrawContext context, String text, int centerX, int y, int color) {
            int width = this.textRenderer.getWidth(text);
            context.drawText(this.textRenderer, text, centerX - width / 2, y, color, true);
            return y + this.textRenderer.fontHeight;
        }

        @Override
        public boolean shouldPause() {
            return true;
        }
    }

    // ============================================================
    // OBIETTIVI DELLA CHALLENGE
    // ============================================================

    private void registerAdvancementListener(MinecraftClient client) {
        if (client.player == null || client.player.networkHandler == null) {
            listenerRegistered = false; // niente mondo/connessione: al prossimo giocatore reale ci registriamo di nuovo
            screenWasOpen = false;
            return;
        }

        // La schermata vanilla degli Advancement (di solito tasto L) si
        // registra come Listener al posto nostro quando si apre, e alla
        // chiusura richiama setListener(null) senza mai ripristinare il
        // nostro: da quel momento in poi non riceveremmo più nessun evento
        // per il resto della sessione. Rilevando la transizione "schermata
        // aperta -> chiusa" ci ri-registriamo appena si chiude una qualsiasi
        // schermata, così ci riprendiamo il listener anche se ce lo hanno
        // rubato, e recuperiamo anche il progresso di eventuali obiettivi
        // completati nel frattempo (setListener replica lo stato attuale).
        boolean screenOpenNow = client.currentScreen != null;
        boolean screenJustClosed = screenWasOpen && !screenOpenNow;
        screenWasOpen = screenOpenNow;

        if (listenerRegistered && !screenJustClosed) {
            return;
        }
        client.player.networkHandler.getAdvancementHandler().setListener(advancementListener);
        listenerRegistered = true;
    }

    private void handleAdvancementProgress(PlacedAdvancement advancement, AdvancementProgress progress) {
        // Log di debug: stampa in console OGNI progresso di advancement
        // ricevuto dal gioco, completato o no. Serve a capire se il
        // Listener funziona affatto e se gli ID che confrontiamo
        // combaciano davvero con quelli reali - guarda la console dopo
        // aver completato un obiettivo e mandami cosa stampa.
        if (advancement != null) {
            System.out.println("[PianoCraft DEBUG] advancement=" + advancement.getAdvancementEntry().id()
                    + " done=" + (progress != null && progress.isDone()));
        }

        if (progress == null || !progress.isDone()) {
            return;
        }
        String advancementId = advancement.getAdvancementEntry().id().toString();

        for (ChallengeGoal goal : challengeGoals) {
            if (!goal.completed && goal.advancementId.equals(advancementId)) {
                goal.completed = true;
                onGoalCompleted(MinecraftClient.getInstance(), goal);
            }
        }
    }

    private void onGoalCompleted(MinecraftClient client, ChallengeGoal goal) {
        if (client.player == null) {
            return;
        }
        client.player.playSound(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0F, 1.0F);
        if (client.inGameHud != null) {
            client.inGameHud.getChatHud().addMessage(
                    Text.literal("✔ Obiettivo completato: " + goal.label).formatted(Formatting.GREEN)
            );
        }

        long completedCount = challengeGoals.stream().filter(g -> g.completed).count();
        if (completedCount >= challengeGoals.size() && !challengeWon) {
            triggerWin();
        }
    }
}