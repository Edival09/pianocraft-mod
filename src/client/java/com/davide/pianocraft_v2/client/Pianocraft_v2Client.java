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
    // NOTE MAPPING (identical to config.py)
    // ============================================================

    // GLFW key -> MIDI note (zone 1 + hotbar from config.py).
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

    // Hotbar MIDI notes: here we want a real ascending natural scale,
    // not the same note class repeated - an exception compared to
    // everything else, which always stays on the same fixed octave.
    private static final Set<Integer> HOTBAR_NOTES = Set.of(72, 74, 76, 77, 79, 81, 83, 84, 86);

    // Keyboard keys that also spawn a particle (in addition to the sound).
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
    // TIMER / END SCREEN
    // ============================================================

    // Countdown: 59:59 (min:sec), as requested.
    private static final int COUNTDOWN_TOTAL_TICKS = (59 * 60 + 59) * 20;
    // Small delay before showing the end screen, so it doesn't pop up
    // abruptly at the exact instant the last goal is completed.
    private static final int WIN_SCREEN_DELAY_TICKS = 10; // 0.5 seconds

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
    // CHALLENGE GOALS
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

    // Advancement listener: the game notifies us when progress changes,
    // instead of us having to poll continuously.
    // NOTE - RISKIEST SPOT IN THE WHOLE FILE: the exact shape of this
    // interface (the names of the 7 required methods) might not be
    // exactly this. If it doesn't compile, same technique that worked
    // last time: open the ClientAdvancementManager class (Cmd+O), look
    // at the decompiled code of the "Listener" interface, and fix the
    // names accordingly.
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
    // INITIALIZATION
    // ============================================================

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);

        // The mod is created only once when the game starts, not once per
        // world: without this, the timer and goals from a previous world
        // stayed "alive" even after entering a new world in the same game
        // session. Timer progress is saved to a file inside the world's
        // own save folder, so re-entering the SAME world resumes where it
        // left off, while a different (or never-played) world starts
        // clean at 59:59 (no saved file for that world).
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> loadOrResetChallengeState(client));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> saveChallengeState(client));

        // Debug client command for testing: /pianocraft_settimer <seconds>
        // sets the countdown to however many seconds remaining you want,
        // so there's no need to wait for 59:59 to test the time-out death.
        // Doesn't touch the server, doesn't require cheats enabled: it's
        // purely an internal field of the mod.
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            dispatcher.register(ClientCommandManager.literal("pianocraft_settimer")
                    .then(ClientCommandManager.argument("secondsRemaining", IntegerArgumentType.integer(0))
                            .executes(context -> {
                                int secondsRemaining = IntegerArgumentType.getInteger(context, "secondsRemaining");
                                elapsedTicks = Math.max(0, COUNTDOWN_TOTAL_TICKS - secondsRemaining * 20);
                                context.getSource().sendFeedback(
                                        Text.literal("[PianoCraft] Timer set to " + secondsRemaining + "s remaining"));
                                return 1;
                            })));
        });

        // Goal panel, always visible in the top-right corner (the webcam
        // overlay sits on the left during livestreams).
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

        // Countdown, always visible top-center.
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
    // MAIN TICK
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

        // Periodic safety save (every 5 seconds): the "real" save happens
        // when leaving the world (DISCONNECT), this is just to avoid
        // losing too much progress in case of a sudden crash.
        if (timerRunning && elapsedTicks % 100 == 0) {
            saveChallengeState(client);
        }
    }

    // Opens the end screen on the tick after the last goal is completed,
    // instead of directly inside onGoalCompleted(). That method gets
    // called from inside the advancement handler's setListener() while
    // it's still "replaying" the state of every goal to the listener:
    // opening a Screen from in there (especially now that we re-register
    // the listener whenever any screen closes) risked re-entering the
    // same cycle and reopening the screen in a loop, resulting in a
    // stuck/opaque screen with no text. Opening it here, outside that
    // stack and behind a guard that only fires once, makes the problem
    // go away.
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
    // NOTE SOUNDS / PARTICLES
    // ============================================================

    private void playPianoNote(MinecraftClient client, int midiNote, boolean spawnParticle) {
        int step;
        if (HOTBAR_NOTES.contains(midiNote)) {
            // Hotbar exception: ascending natural scale (0-14), not the
            // same note class repeated.
            step = midiNote - 72;
        } else {
            // Everything else: always the same fixed octave (0-11).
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
    // TIMER / NETHER DETECTION
    // ============================================================

    private void tickRunTimer(MinecraftClient client) {
        if (client.world == null) {
            return;
        }

        if (!timerRunning && !challengeWon && !deathTriggered) {
            timerRunning = true;
        }

        // client.isPaused() is true both with the pause menu open (ESC) and
        // with "Pause on lost focus" - in either case the countdown must
        // not advance.
        if (timerRunning && !challengeWon && !deathTriggered && !client.isPaused()) {
            elapsedTicks++;
            if (elapsedTicks >= COUNTDOWN_TOTAL_TICKS) {
                timerRunning = false;
                deathTriggered = true;
                killPlayerInstantly(client);
            }
        }
    }

    // The countdown runs out: actually kills the player. The mod only has
    // a client entrypoint, so we can't apply damage directly (it would get
    // corrected back by the server on the next tick) - we hook into the
    // local integrated server (available in singleplayer) and use its
    // executor to do it thread-safely, exactly like the vanilla /kill
    // command does.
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

    // Resets all challenge state - used when there's no previous save for
    // the world (new world, or never played with the challenge active).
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

    // File inside the world's own save folder (not the mod's folder): this
    // way progress follows the world, not the game session. Only the
    // countdown needs to be saved/restored - completion of the 5 goals is
    // already derived on its own from Minecraft's real advancement data
    // (persisted by Minecraft itself), via the Listener replay on every
    // world entry.
    private static final String CHALLENGE_STATE_FILENAME = "pianocraft_challenge.properties";

    private Path getChallengeStateFile(MinecraftClient client) {
        IntegratedServer server = client.getServer();
        if (server == null) {
            return null; // no integrated world (e.g. multiplayer): no persistence possible
        }
        return server.getSavePath(WorldSavePath.ROOT).resolve(CHALLENGE_STATE_FILENAME);
    }

    // Called on every world entry: loads the saved progress for THAT
    // world if it exists, otherwise starts clean (new world, or never
    // played).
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
            timerRunning = false; // restarts on its own on the next tick, if needed
            winScreenDelayRemaining = 0;
            listenerRegistered = false;
            screenWasOpen = false;
            for (ChallengeGoal goal : challengeGoals) {
                goal.completed = false; // restored from the real advancement replay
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
            props.store(out, "PianoCraft challenge state - do not edit by hand");
        } catch (IOException e) {
            // best-effort save: if it fails, we retry on the next round
        }
    }

    // Called when the last of the 5 goals is completed. Only marks the
    // state: the screen itself is actually opened on the next tick, see
    // showWinScreenIfNeeded().
    private void triggerWin() {
        challengeWon = true;
        timerRunning = false;
        finalElapsedTicks = elapsedTicks;
        winScreenDelayRemaining = WIN_SCREEN_DELAY_TICKS;
    }

    // ============================================================
    // END SCREEN
    // ============================================================

    private static class ChallengeCompleteScreen extends Screen {
        // Same vanilla "End Poem" background and same "PIANOCRAFT" logo
        // used in the resource pack for the main menu - static images
        // instead of relying on in-game rendering, to avoid the
        // complications seen with the dark transparent background.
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

            // Palette inspired by the End Poem: green for "key" phrases,
            // cyan for the rest. drawText (not drawCenteredTextWithShadow,
            // never successfully tested on this screen) with manual
            // centering, the exact same method already proven in the
            // goal panel.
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
    // CHALLENGE GOALS
    // ============================================================

    private void registerAdvancementListener(MinecraftClient client) {
        if (client.player == null || client.player.networkHandler == null) {
            listenerRegistered = false; // no world/connection: we register again on the next real player
            screenWasOpen = false;
            return;
        }

        // The vanilla Advancements screen (usually the L key) registers
        // itself as the Listener in our place when it opens, and calls
        // setListener(null) on close without ever restoring ours: from
        // that point on we'd receive no more events for the rest of the
        // session. By detecting the "screen open -> closed" transition we
        // re-register ourselves as soon as any screen closes, so we get
        // the listener back even if it was taken from us, and we also
        // recover progress for any goals completed in the meantime
        // (setListener replays the current state).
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
        // Debug log: prints EVERY advancement progress event received from
        // the game to the console, completed or not. Useful to check
        // whether the Listener works at all and whether the IDs we
        // compare against actually match the real ones - check the
        // console after completing a goal and see what it prints.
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
                    Text.literal("✔ Goal complete: " + goal.label).formatted(Formatting.GREEN)
            );
        }

        long completedCount = challengeGoals.stream().filter(g -> g.completed).count();
        if (completedCount >= challengeGoals.size() && !challengeWon) {
            triggerWin();
        }
    }
}