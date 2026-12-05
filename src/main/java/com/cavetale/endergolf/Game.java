package com.cavetale.endergolf;

import com.cavetale.area.struct.Area;
import com.cavetale.area.struct.AreasFile;
import com.cavetale.core.event.hud.PlayerHudEvent;
import com.cavetale.core.event.hud.PlayerHudPriority;
import com.cavetale.core.event.minigame.MinigameMatchCompleteEvent;
import com.cavetale.core.event.minigame.MinigameMatchType;
import com.cavetale.core.font.Unicode;
import com.cavetale.core.playercache.PlayerCache;
import com.cavetale.core.struct.Cuboid;
import com.cavetale.core.struct.Vec2i;
import com.cavetale.core.struct.Vec3i;
import com.cavetale.endergolf.sql.SQLMapPlayerBest;
import com.cavetale.magicmap.event.MagicMapCursorEvent;
import com.cavetale.mytems.Mytems;
import com.cavetale.mytems.item.font.Glyph;
import com.cavetale.mytems.util.Collision;
import com.cavetale.mytems.util.Entities;
import com.winthier.creative.BuildWorld;
import com.winthier.creative.file.Files;
import com.winthier.creative.review.MapReview;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.TypedKey;
import io.papermc.paper.registry.keys.tags.ItemTypeTagKeys;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;
import lombok.Data;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Difficulty;
import org.bukkit.GameMode;
import org.bukkit.GameRule;
import org.bukkit.GameRules;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Sign;
import org.bukkit.block.data.Waterlogged;
import org.bukkit.block.sign.Side;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.SulfurCube;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemType;
import org.bukkit.map.MapCursor;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import static com.cavetale.core.font.Unicode.subscript;
import static com.cavetale.core.font.Unicode.tiny;
import static io.papermc.paper.datacomponent.item.ItemLore.lore;
import static io.papermc.paper.datacomponent.item.LodestoneTracker.lodestoneTracker;
import static net.kyori.adventure.text.Component.empty;
import static net.kyori.adventure.text.Component.join;
import static net.kyori.adventure.text.Component.space;
import static net.kyori.adventure.text.Component.text;
import static net.kyori.adventure.text.Component.textOfChildren;
import static net.kyori.adventure.text.JoinConfiguration.separator;
import static net.kyori.adventure.text.event.ClickEvent.runCommand;
import static net.kyori.adventure.text.event.HoverEvent.showText;
import static net.kyori.adventure.text.format.NamedTextColor.*;
import static net.kyori.adventure.text.format.TextDecoration.*;
import static net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText;
import static net.kyori.adventure.title.Title.Times.times;
import static net.kyori.adventure.title.Title.title;

/**
 * To create a valid game:
 *
 * - Call the constructor.
 * - Add any number of players.
 * - Call loadWorldAndEnableLater.
 *
 * The game will then be ticked.
 */
@Data
public final class Game {
    private static final double BALL_SCALE = 1.0;
    private static final double PUTTING_SCALE = 0.5;
    private static final double PUTTING_DISTANCE_SQUARED = 64.0;
    private static final boolean BALL_CAMERA_ENABLED = true;

    private final EndergolfPlugin plugin;
    private final BuildWorld buildWorld;
    private MapReview mapReview;
    private World world;
    private final List<Cuboid> forceLoadedAreas = new ArrayList<>();
    private final List<Cuboid> deadZones = new ArrayList<>();
    private final Map<UUID, GamePlayer> players = new HashMap<>();
    private final Set<Vec2i> scannedChunks = new HashSet<>();
    private boolean finished;
    private State state = State.INIT;
    private Vec3i teeVector;
    private Cuboid holeArea;
    private Location holeLocation;
    private int par;
    private int globalBest;
    private int maxStrokes;
    private int totalPlaying;
    private int totalNotFinished;
    private UUID logTarget;
    private final Random random = new Random();
    private boolean singleplayer;
    private final Map<UUID, Set<Entity>> hiddenEntities = new HashMap<>();
    // Updated in tick()
    private Instant now;
    private List<Component> scoreLines = new ArrayList<>();
    // Countdown
    private Instant countdownStart;
    private Instant countdownStop;
    private long countdownSeconds;
    // Play
    private List<Vec3i> safeCoinVectors = new ArrayList<>();
    // End
    private Instant endStart;
    private Instant endStop;
    private long endSeconds;
    private float endProgress;

    public enum State {
        INIT,
        COUNTDOWN,
        PLAY,
        END,
        ;
    }

    public static Game in(World world) {
        return EndergolfPlugin.endergolfPlugin().getGames().getGameIn(world);
    }

    public GamePlayer addPlayer(Player player) {
        final GamePlayer gamePlayer = new GamePlayer(this, player);
        gamePlayer.setPlaying(true);
        players.put(gamePlayer.getUuid(), gamePlayer);
        return gamePlayer;
    }

    public GamePlayer getGamePlayer(UUID uuid) {
        return players.get(uuid);
    }

    public GamePlayer getGamePlayer(Player player) {
        return getGamePlayer(player.getUniqueId());
    }

    public List<Player> getPresentPlayers() {
        if (world == null) return List.of();
        return world.getPlayers();
    }

    public void loadWorldAndEnableLater() {
        if (world != null) {
            throw new IllegalStateException("[" + getWorldName() + "] World already loaded");
        }
        buildWorld.makeLocalCopyAsync(this::setWorldAndEnable);
    }

    public void setWorldAndEnable(World theWorld) {
        if (!plugin.isEnabled()) {
            Files.deleteWorld(theWorld);
            return;
        }
        world = theWorld;
        try {
            prepareWorld();
            plugin.getGames().addAndEnable(this);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.SEVERE, "Starting game " + getWorldName(), exception);
            disable();
        }
    }

    private void prepareWorld() {
        world.setDifficulty(Difficulty.PEACEFUL);
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setGameRule(GameRule.DO_WEATHER_CYCLE, false);
        world.setGameRule(GameRules.FALL_DAMAGE, false);
        world.setGameRule(GameRules.DROWNING_DAMAGE, false);
        world.setGameRule(GameRule.PVP, false);
        world.setGameRule(GameRule.FIRE_DAMAGE, false);
        world.setViewDistance(32);
        if (world.getWorldBorder().getSize() < 1024.0) {
            world.getWorldBorder().setSize(1024.0);
        }
    }

    private void loadAreas() {
        final AreasFile areasFile = AreasFile.load(world, "Endergolf");
        if (areasFile == null) {
            throw new IllegalStateException("No Endergolf areas file");
        }
        for (Area area : areasFile.find("tee")) {
            if (teeVector != null) {
                throw new IllegalStateException("Multiple tee areas");
            }
            this.teeVector = area.getMin();
        }
        for (Area area : areasFile.find("hole")) {
            if (holeArea != null) {
                throw new IllegalStateException("Multiple hole areas");
            }
            this.holeArea = area.toCuboid();
        }
        if (teeVector == null) {
            throw new IllegalStateException("No tee vector");
        }
        if (holeArea == null) {
            throw new IllegalStateException("No hole area");
        }
        for (Area area : areasFile.find("load")) {
            forceLoadedAreas.add(area.toCuboid());
        }
        for (Area area : areasFile.find("dead")) {
            deadZones.add(area.toCuboid());
        }
    }

    public boolean ifLogPlayer(Consumer<Player> callback) {
        if (logTarget == null) return false;
        final Player player = Bukkit.getPlayer(logTarget);
        if (player == null || !world.equals(player.getWorld())) return false;
        callback.accept(player);
        return true;
    }

    public void log(String msg) {
        plugin.getLogger().info("[" + getWorldName() + "] " + msg);
        ifLogPlayer(p -> p.sendMessage(text("[log] " + msg, YELLOW)));
    }

    public void warn(String msg) {
        plugin.getLogger().severe("[" + getWorldName() + "] " + msg);
        ifLogPlayer(p -> p.sendMessage(text("[log] " + msg, RED)));
    }

    private void setPar(int value) {
        this.par = value;
        this.maxStrokes = singleplayer
            ? Math.max(par + 20, par * 3)
            : Math.max(par + 10, par * 2);
    }

    public void enable() {
        if (world == null) {
            throw new IllegalStateException("World not loaded");
        }
        try {
            loadAreas();
        } catch (IllegalStateException ise) {
            ifLogPlayer(p -> p.sendMessage(text("[log] " + ise.getMessage(), DARK_RED)));
            throw new IllegalStateException(getWorldName(), ise);
        }
        players.values().removeIf(gp -> gp.getPlayer() == null);
        if (players.isEmpty()) {
            throw new IllegalStateException("[" + getWorldName() + "] No players");
        }
        final Vec3i holeCenter = holeArea.getCenter();
        holeLocation = holeCenter.toCenterFloorLocation(world);
        holeLocation.setYaw(180f); // MagicMap Icon
        // Force load all chunks
        final Set<Vec2i> forceLoadedChunks = new HashSet<>();
        forceLoadedChunks.add(teeVector.blockToChunk());
        forceLoadedChunks.addAll(holeArea.blockToChunk().enumerateHorizontally());
        for (Cuboid forceLoadedArea : forceLoadedAreas) {
            forceLoadedChunks.addAll(forceLoadedArea.blockToChunk().enumerateHorizontally());
        }
        log("Force loading " + forceLoadedChunks.size() + " chunks");
        for (Vec2i c : forceLoadedChunks) {
            world.getChunkAtAsync(c.x, c.z, (Consumer<Chunk>) chunk -> {
                    if (world == null) return;
                    chunk.addPluginChunkTicket(plugin);
                    scanChunk(chunk);
                });
        }
        // Compute distance and par
        final int distance = teeVector.toVec2i().roundedDistance(holeArea.getCenter().toVec2i());
        if (par == 0) {
            setPar(Math.max(3, (distance - 1) / 50 + 1));
        }
        final Material teeMaterial = teeVector.add(0, -1, 0).toBlock(world).getType();
        final boolean canEquipTeeMaterial = canEquipBallMaterial(teeMaterial);
        // Players
        for (GamePlayer gp : List.copyOf(players.values())) {
            final Player player = gp.getPlayer();
            if (player == null) {
                players.remove(gp.getUuid());
                continue;
            }
            gp.setBallLocation(teeVector.toCenterFloorLocation(world));
            if (canEquipTeeMaterial) gp.setBallMaterial(teeMaterial);
            gp.setDistance(distance);
            gp.updateWind();
            teleport(player, directAtHole(world.getSpawnLocation()));
            player.getInventory().clear();
            player.setGameMode(GameMode.SPECTATOR);
        }
        if (players.isEmpty()) {
            throw new IllegalStateException("[" + getWorldName() + "] No players");
        }
        mapReview = MapReview.start(world, buildWorld);
        buildWorld.announceMap(world);
        plugin.getDatabase().find(SQLMapPlayerBest.class)
            .eq("mapPath", buildWorld.getPath())
            .findListAsync(list -> {
                    if (world == null || list.isEmpty()) return;
                    list.sort(Comparator.comparing(SQLMapPlayerBest::getStrokes));
                    globalBest = list.get(0).getStrokes();
                    final Component announcement = textOfChildren(
                        Mytems.GOLD_MEDAL,
                        text(" Best of all time: ", WHITE),
                        text(PlayerCache.nameForUuid(list.get(0).getPlayer()), GREEN),
                        text(" with ", WHITE),
                        text(list.get(0).getStrokes(), GREEN),
                        text(" strokes", WHITE)
                    );
                    for (Player player : getPresentPlayers()) {
                        player.sendMessage(announcement);
                    }
                    for (SQLMapPlayerBest row : list) {
                        final Player player = Bukkit.getPlayer(row.getPlayer());
                        if (player != null && world.equals(player.getWorld())) {
                            player.sendMessage(
                                textOfChildren(
                                    Mytems.GOLD_MEDAL,
                                    text(" Personal best: ", WHITE),
                                    text(row.getStrokes(), GREEN)
                                )
                            );
                        }
                    }
                });
        setState(State.COUNTDOWN);
    }

    public void scanChunk(Chunk chunk) {
        final Vec2i vector = Vec2i.of(chunk);
        if (!scannedChunks.add(vector)) return;
        for (BlockState blockState : chunk.getTileEntities()) {
            if (blockState instanceof Sign sign) {
                final String firstLine = plainText().serialize(sign.getSide(Side.FRONT).line(0));
                final String secondLine = plainText().serialize(sign.getSide(Side.FRONT).line(1));
                if (!firstLine.equalsIgnoreCase("[par]")) continue;
                try {
                    setPar(Integer.parseInt(secondLine));
                } catch (IllegalArgumentException iae) {
                    warn("Bad par sign: " + secondLine + " at " + Vec3i.of(sign.getBlock()));
                }
                log("Setting par to " + par + " via sign at " + Vec3i.of(sign.getBlock()));
                sign.getBlock().setType(Material.AIR);
            }
        }
    }

    public boolean skip() {
        switch (state) {
        case COUNTDOWN:
            countdownStop = now;
            return true;
        default:
            return false;
        }
    }

    public void disable() {
        if (world != null) {
            clearVisibility();
            for (GamePlayer gp : players.values()) {
                final Player player = gp.getPlayer();
                if (player != null) leaveBallCamera(player, false);
                removeBall(gp);
                gp.clearPreviewEntities();
            }
            MapReview.stop(world);
            world.removePluginChunkTickets(plugin);
            for (Player player : world.getPlayers()) {
                plugin.getLobby().warp(player);
            }
            Files.deleteWorld(world);
            world = null;
        }
    }

    /**
     * Transition from the current state to a new state.
     */
    public void setState(final State newState) {
        final State oldState = this.state;
        log("State " + oldState + " => " + newState);
        // Exit
        switch (oldState) {
        default: break;
        }
        // Enter
        switch (newState) {
        case COUNTDOWN:
            countdownStart = Instant.now();
            countdownSeconds = singleplayer
                ? 3
                : 10;
            countdownStop = countdownStart.plus(Duration.ofSeconds(countdownSeconds));
            break;
        case PLAY:
            for (Player player : getPresentPlayers()) {
                player.showTitle(
                    title(empty(),
                          text("Game Start", GREEN, ITALIC),
                          times(
                              Duration.ZERO,
                              Duration.ofSeconds(2),
                              Duration.ZERO
                          )
                    )
                );
                player.playSound(player, Sound.ENTITY_FIREWORK_ROCKET_BLAST, SoundCategory.MASTER, 0.5f, 1.5f);
            }
            for (GamePlayer gp : players.values()) {
                if (!gp.isPlaying()) {
                    gp.setState(GamePlayer.State.SPECTATE);
                } else {
                    gp.setState(GamePlayer.State.WAIT);
                    gp.setWaitingSince(now);
                }
            }
            break;
        case END:
            determineWinners();
            endStart = now;
            endSeconds = 30L;
            endStop = now.plus(Duration.ofSeconds(endSeconds));
            endProgress = 1f;
            if (!plugin.getSaveTag().isEvent()) {
                final Component message = textOfChildren(Mytems.MOUSE_LEFT, text(" Click here to return to the lobby", GREEN, BOLD))
                    .hoverEvent(showText(text("/golf quit", GRAY)))
                    .clickEvent(runCommand("/golf quit"));
                for (Player player : getPresentPlayers()) {
                    player.sendMessage(message);
                }
            }
            break;
        default: break;
        }
        // Set
        this.state = newState;
    }

    public void tick() {
        now = Instant.now();
        switch (state) {
        case COUNTDOWN: {
            if (now.isAfter(countdownStop)) {
                setState(State.PLAY);
                return;
            }
            final long secondsLeft = Duration.between(now, countdownStop).toSeconds();
            if (secondsLeft < countdownSeconds) {
                for (Player player : getPresentPlayers()) {
                    player.showTitle(
                        title(
                            text(countdownSeconds, GREEN),
                            text("Get Ready", GREEN)
                        )
                    );
                    player.playSound(player, Sound.BLOCK_NOTE_BLOCK_IRON_XYLOPHONE, SoundCategory.MASTER, 0.5f, 2f - (float) countdownSeconds * 0.1f);
                }
                countdownSeconds = secondsLeft;
            }
            break;
        }
        case PLAY:
            int notObsolete = 0;
            final List<GamePlayer> waitingPlayers = new ArrayList<>();
            // Check on all players and tick them
            totalPlaying = 0;
            totalNotFinished = 0;
            for (GamePlayer gp : players.values()) {
                final Player player = gp.getPlayer();
                tickPlay(gp, player);
                if (gp.isPlaying()) {
                    totalPlaying += 1;
                    if (!gp.isObsolete()) {
                        notObsolete += 1;
                    }
                    if (!gp.isFinished() && !gp.isDisqualified()) {
                        totalNotFinished += 1;
                    }
                }
                if (gp.isPlaying() && gp.getState() == GamePlayer.State.WAIT && gp.getWaitingSince() != null
                    && player != null && world.equals(player.getWorld()) && now.isAfter(gp.getStrokeCooldown())) {
                    waitingPlayers.add(gp);
                }
            }
            if (notObsolete == 0) {
                clearVisibility();
                setState(State.END);
                return;
            }
            // Give all waiting players a chance to stroke
            waitingPlayers.sort(Comparator.comparing(GamePlayer::getWaitingSince));
            for (GamePlayer gp : waitingPlayers) {
                if (gp.getStrokeCount() > maxStrokes) {
                    gp.setState(GamePlayer.State.DNF);
                    gp.setFinishedSince(now);
                    gp.setDisqualified(true);
                    removeBall(gp);
                    final Player player = gp.getPlayer();
                    if (player != null) {
                        player.showTitle(
                            title(text("Blow Up", DARK_RED),
                                  text("Disqualified", DARK_RED),
                                  times(
                                      Duration.ofSeconds(1),
                                      Duration.ofSeconds(3),
                                      Duration.ofSeconds(1)
                                  )
                            )
                        );
                    }
                    final Component message = text(player.getName() + " had a bad round and was disqualified", DARK_RED);
                    for (Player p : getPresentPlayers()) {
                        p.sendMessage(message);
                    }
                    continue;
                }
                final Vec3i ballVector = Vec3i.of(gp.getBallLocation());
                final Stroke stroke = new Stroke(now, now.plusSeconds(singleplayer ? 180 : 60));
                safeCoinVectors.add(ballVector);
                ensureBall(gp);
                gp.setStroke(stroke);
                gp.setState(GamePlayer.State.STROKE);
                gp.updateWind();
                final Player player = gp.getPlayer();
                if (player.getGameMode() == GameMode.SPECTATOR) {
                    teleport(player, directAtHole(gp.getBallLocation().clone().add(0.0, 1.0, 0.0)));
                    player.setGameMode(GameMode.ADVENTURE);
                    player.getInventory().clear();
                    player.getInventory().setItem(0, GolfClub.createItemStack());
                    player.getInventory().setHeldItemSlot(0);
                    player.getInventory().addItem(makeBallCompass());
                    player.getInventory().addItem(Mytems.BINOCULARS.createItemStack());
                    player.getInventory().setItemInOffHand(Mytems.MAGIC_MAP.createItemStack());
                    player.getInventory().setBoots(Mytems.SNEAKERS.createItemStack());
                    player.getInventory().addItem(Mytems.BLIND_EYE.createItemStack());
                    player.getInventory().addItem(makeMulliganItem());
                }
                updateBallCompass(player, gp);
            }
            updateVisibility();
            break;
        case END:
            if (world.getPlayers().isEmpty() || now.isAfter(endStop)) {
                finished = true;
            } else {
                final Duration totalEndTime = Duration.between(endStart, endStop);
                final Duration remainingEndTime = Duration.between(now, endStop);
                endSeconds = remainingEndTime.toSeconds();
                endProgress = (float) remainingEndTime.toMillis() / (float) totalEndTime.toMillis();
            }
            break;
        default: break;
        }
    }

    void applyWeather(final Vector velocity, final GamePlayer gp) {
        velocity.add(gp.getWindVector().clone().multiply(0.0625));
        if (gp.getBall().isInRain()) {
            velocity.setY(velocity.getY() - 0.15);
        }
    }

    private void tickPlay(final GamePlayer gp, final Player player) {
        if (player == null || !world.equals(player.getWorld())) {
            if (player != null) leaveBallCamera(player, false);
            // Player is offline
            // Record offline time
            if (gp.getOfflineSince() == null) {
                gp.setOfflineSince(now);
            }
            // Cancel current stroke if any
            if (gp.getState() == GamePlayer.State.STROKE) {
                gp.setState(GamePlayer.State.WAIT);
                gp.setStroke(null);
                gp.clearPreviewEntities();
            }
            if (gp.getState() == GamePlayer.State.FLIGHT) {
                gp.setState(GamePlayer.State.WAIT);
                gp.setWaitingSince(now);
            }
            removeBall(gp);
            // Remove from game
            if (gp.isPlaying() && Duration.between(gp.getOfflineSince(), now).toSeconds() > 60L) {
                log("Removing " + gp.getName() + " because they have been offline too long");
                gp.setPlaying(false);
                gp.setState(GamePlayer.State.SPECTATE);
            }
            return;
        }
        gp.setOfflineSince(null);
        switch (gp.getState()) {
        case WAIT:
            // Switching from WAIT to STROKE is handled outside this
            // function because we must order all waiting players by
            // their waitingSince timestamp.
            break;
        case STROKE:
            if (now.isAfter(gp.getStroke().getEndTime())) {
                // Timeout
                gp.setStroke(null);
                gp.setPlaying(false);
                gp.setObsolete(true);
                gp.setState(GamePlayer.State.OBSOLETE);
                gp.clearPreviewEntities();
                gp.setDisqualified(true);
                removeBall(gp);
                player.showTitle(
                    title(
                        text("Timeout", DARK_RED),
                        text("Disqualified", DARK_RED),
                        times(
                            Duration.ofSeconds(1),
                            Duration.ofSeconds(3),
                            Duration.ofSeconds(1)
                        )
                    )
                );
                final Component message = text(player.getName() + " timed out and was disqualified", DARK_RED);
                for (Player p : getPresentPlayers()) {
                    p.sendMessage(message);
                }
            } else {
                ensureBall(gp);
                if (!drawStrokePreview(gp, player, gp.getStroke())) gp.clearPreviewEntities();
            }
            break;
        case FLIGHT:
            tickBall(gp, player);
            break;
        case FINISH: case DNF: {
            final Duration finishTime = Duration.between(gp.getFinishedSince(), now);
            if (finishTime.toSeconds() >= 5) {
                mapReview.remindOnce(player);
            }
            if (finishTime.toSeconds() >= 10) {
                gp.setState(GamePlayer.State.OBSOLETE);
                gp.setObsolete(true);
            }
            break;
        }
        case OBSOLETE: break;
        default: break;
        }
        if (gp.isPlaying() && !gp.isDisqualified() && gp.getBallCamera() == null && plugin.getSaveTag().isEvent()) {
            // All the coin logic goes here
            if (gp.getCoinCooldown() == null) {
                gp.setCoinCooldown(now.plus(Duration.ofSeconds(5)));
            } else if (gp.getCoinCooldown().isBefore(now)) {
                if (tryToSpawnCoin(gp, player)) {
                    gp.setCoinCooldown(now.plus(Duration.ofSeconds(20)));
                }
            }
            for (Vec3i playerVector : List.of(Vec3i.of(player.getLocation()), Vec3i.of(player.getEyeLocation()))) {
                if (gp.getCoins().containsKey(playerVector)) {
                    // Collect coin
                    gp.getCoins().remove(playerVector).remove();
                    plugin.getSaveTag().addScore(gp.getUuid(), 1);
                    plugin.saveSaveTag();
                    plugin.computeHighscore();
                    log(player.getName() + " collected coin at " + playerVector);
                    player.playSound(playerVector.toCenterLocation(world), Sound.ENTITY_ITEM_PICKUP, SoundCategory.MASTER, 0.5f, 2f);
                    player.spawnParticle(Particle.BLOCK, playerVector.toCenterLocation(world), 32, 0.25f, 0.25f, 0.25f, 0f, Material.GOLD_BLOCK.createBlockData());
                    player.sendMessage(textOfChildren(Mytems.GOLDEN_COIN, text(" You picked up one point!", GOLD, BOLD)));
                }
            }
        }
    }

    /**
     * Give the player a preview of where their ball might fly if they
     * hit it. Before locking aim, the player must target the ball.
     *
     * @param gp the GamePlayer
     * @param player the player
     * @param stroke the current stroke
     * @return true if the preview was drawn
     */
    private boolean drawStrokePreview(final GamePlayer gp, final Player player, final Stroke stroke) {
        final Duration totalStrokeTime = Duration.between(stroke.getStartTime(), stroke.getEndTime());
        final Duration remainingStrokeTime = Duration.between(now, stroke.getEndTime());
        gp.setStrokeProgress((float) remainingStrokeTime.toMillis() / (float) totalStrokeTime.toMillis());
        if (!GolfClub.isClub(player.getInventory().getItemInMainHand())) return false;
        final Vector direction = stroke.getAimDirection() != null ? stroke.getAimDirection() : getAimDirection(player, gp.getBall());
        if (direction == null) return false;
        final Vector velocity = getBallVelocity(direction, stroke, player.getPitch());
        gp.prepareNewPreview();
        BallPreview.draw(this, gp, player, velocity);
        gp.trimPreviewEntities();
        return true;
    }

    public String getWorldName() {
        if (world == null) return "null";
        return world.getName();
    }

    public Location getTeeLocation() {
        return teeVector.toCenterLocation(world);
    }

    public void teleport(Player player, Location location) {
        player.eject();
        player.leaveVehicle();
        player.setHealth(player.getAttribute(Attribute.MAX_HEALTH).getValue());
        player.setFoodLevel(20);
        player.setSaturation(20f);
        for (PotionEffect effect : player.getActivePotionEffects()) {
            player.removePotionEffect(effect.getType());
        }
        player.teleport(location);
        player.setFallDistance(0);
        player.setVelocity(new Vector());
    }

    public Location directAtHole(Location location) {
        final Vector direction = holeLocation.toVector().subtract(location.toVector());
        location.setDirection(direction);
        return location;
    }

    public void onPlayerInteract(final PlayerInteractEvent event) {
        final Action action = event.getAction();
        final boolean rightClick = action == Action.RIGHT_CLICK_BLOCK || action == Action.RIGHT_CLICK_AIR;
        if (!rightClick && action != Action.LEFT_CLICK_BLOCK && action != Action.LEFT_CLICK_AIR) return;
        final Player player = event.getPlayer();
        if (rightClick && event.hasItem() && event.getItem().getType() == Material.COMPASS) {
            event.setCancelled(true);
            onPlayerUseCompass(player);
            return;
        }
        if (rightClick && event.hasItem() && event.getItem().getType() == Material.ARROW) {
            event.setCancelled(true);
            onPlayerUseMulligan(player);
            return;
        }
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (rightClick) {
            if (onClubRightClick(player)) event.setCancelled(true);
            return;
        }
        if (hitBall(player, null)) event.setCancelled(true);
    }

    public boolean hitBall(final Player player, final Entity target) {
        if (!GolfClub.isClub(player.getInventory().getItemInMainHand())) return false;
        final GamePlayer gp = getGamePlayer(player);
        if (gp == null || gp.getState() != GamePlayer.State.STROKE || gp.getBall() == null) return false;
        final SulfurCube ball = gp.getBall();
        if (!ball.isValid()) return false;
        final Stroke stroke = gp.getStroke();
        final int tick = Bukkit.getCurrentTick();
        // Ignore the arm swing a right click can generate in Adventure mode.
        if (tick - gp.getClubRightClickTick() <= 1) return false;
        if (stroke.getAimDirection() == null) {
            if (target != null && !target.equals(ball)) return false;
            final Vector direction = getAimDirection(player, ball);
            if (direction == null) return false;
            stroke.lockAim(direction, player.getPitch(), tick);
            player.playSound(player, Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 0.5f, 1f);
            return true;
        }
        // A single click can produce both an attack and an interact event.
        if (tick - stroke.getAimTick() <= 1) return true;
        final Vector velocity = getBallVelocity(stroke.getAimDirection(), stroke, player.getPitch());
        gp.clearPreviewEntities();
        gp.setStroke(null);
        gp.setState(GamePlayer.State.FLIGHT);
        gp.setStrokeCount(gp.getStrokeCount() + 1);
        gp.setLastFlightLocation(ball.getLocation());
        gp.setLastGroundContact(null);
        gp.setFlightStart(now);
        gp.setSettledTicks(0);
        ball.setGravity(true);
        ball.setVelocity(velocity);
        if (BALL_CAMERA_ENABLED) startBallCamera(gp, player, ball);
        world.playSound(ball.getLocation(), Sound.BLOCK_NOTE_BLOCK_IRON_XYLOPHONE, SoundCategory.MASTER, 1f, 0.5f);
        return true;
    }

    private void startBallCamera(final GamePlayer gp, final Player player, final SulfurCube ball) {
        if (player.getGameMode() == GameMode.SPECTATOR) return;
        final GamePlayer.BallCamera camera = new GamePlayer.BallCamera(player.getGameMode(), player.getLocation());
        player.setGameMode(GameMode.SPECTATOR);
        if (player.getGameMode() != GameMode.SPECTATOR) return;
        gp.setBallCamera(camera);
        orientBallCamera(ball, ball.getVelocity());
        player.setSpectatorTarget(ball);
        if (!ball.equals(player.getSpectatorTarget())) leaveBallCamera(player, true);
    }

    Location leaveBallCamera(final Player player, final boolean returnToOrigin) {
        final GamePlayer gp = getGamePlayer(player);
        if (gp == null || gp.getBallCamera() == null) return null;
        final GamePlayer.BallCamera camera = gp.getBallCamera();
        gp.setBallCamera(null);
        if (player.getGameMode() == GameMode.SPECTATOR) {
            player.setSpectatorTarget(null);
            player.setGameMode(camera.gameMode());
        }
        if (returnToOrigin && world.equals(player.getWorld())) teleport(player, camera.origin());
        return camera.origin();
    }

    private void orientBallCamera(final SulfurCube ball, final Vector movement) {
        if (movement.getX() * movement.getX() + movement.getZ() * movement.getZ() < 0.0004) return;
        final float yaw = (float) Math.toDegrees(Math.atan2(-movement.getX(), movement.getZ()));
        ball.setRotation(yaw, 0.0f);
    }

    private void returnPlayerToBall(final Player player, final Location ballLocation) {
        final Location origin = leaveBallCamera(player, false);
        Location destination = ballLocation.clone();
        if (!canStandAt(player, destination)) {
            Location nearest = null;
            double nearestDistance = Double.POSITIVE_INFINITY;
            for (int x = -2; x <= 2; x += 1) {
                for (int z = -2; z <= 2; z += 1) {
                    for (int y = -1; y <= 1; y += 1) {
                        final Location candidate = new Location(world, ballLocation.getBlockX() + x + 0.5,
                                                                ballLocation.getBlockY() + y, ballLocation.getBlockZ() + z + 0.5);
                        final double distance = ballLocation.distanceSquared(candidate);
                        if (distance < nearestDistance && canStandAt(player, candidate)) {
                            nearest = candidate;
                            nearestDistance = distance;
                        }
                    }
                }
            }
            destination = nearest != null ? nearest : origin != null ? origin : player.getLocation();
        }
        if (destination.getX() != holeLocation.getX() || destination.getZ() != holeLocation.getZ()) {
            directAtHole(destination);
        } else {
            destination.setYaw(player.getYaw());
            destination.setPitch(0.0f);
        }
        teleport(player, destination);
    }

    private boolean canStandAt(final Player player, final Location location) {
        if (location.getY() < world.getMinHeight() || location.getY() + 1.8 > world.getMaxHeight()) return false;
        final double radius = player.getWidth() * 0.5;
        final BoundingBox box = new BoundingBox(location.getX() - radius, location.getY(), location.getZ() - radius,
                                                location.getX() + radius, location.getY() + Math.max(player.getHeight(), 1.8), location.getZ() + radius);
        return BallPreview.chunksLoaded(world, box) && !isWet(location.getBlock()) && !Collision.collidesWithBlock(world, box)
            && BallPreview.findSupport(world, box) != null;
    }

    public boolean onClubRightClick(final Player player) {
        final GamePlayer gp = getGamePlayer(player);
        if (gp == null || !gp.isPlaying() || gp.getState() != GamePlayer.State.STROKE) return false;
        final ItemStack club = player.getInventory().getItemInMainHand();
        if (!GolfClub.isClub(club)) return false;
        final int tick = Bukkit.getCurrentTick();
        // A right click on a target can also send a use-item packet.
        if (gp.getClubRightClickTick() != tick) {
            gp.setClubRightClickTick(tick);
            if (gp.getStroke().getAimDirection() != null) {
                gp.getStroke().setAimDirection(null);
                player.playSound(player, Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 0.5f, 0.8f);
            }
        }
        return true;
    }

    private void finishHole(final GamePlayer gp, final Location location) {
        gp.setFinished(true);
        gp.setPreviousBallLocation(null);
        gp.setBallLocation(location);
        gp.setState(GamePlayer.State.FINISH);
        gp.setFinishedSince(now);
        final Player finisher = gp.getPlayer();
        if (finisher != null && world.equals(finisher.getWorld())) returnPlayerToBall(finisher, location);
        removeBall(gp);
        buildScoreLines();
        final int strokes = gp.getStrokeCount();
        log("" + gp.getName()
            + " finished with " + strokes + "/" + par + " strokes: "
            + gp.getPerformanceString());
        plugin.getDatabase().scheduleAsyncTask(() -> {
                final SQLMapPlayerBest best = plugin.getDatabase().find(SQLMapPlayerBest.class)
                    .eq("mapPath", buildWorld.getPath())
                    .eq("player", gp.getUuid())
                    .findUnique();
                if (best == null) {
                    plugin.getDatabase().insert(new SQLMapPlayerBest(buildWorld.getPath(), gp.getUuid(), strokes, new Date()));
                } else if (best.getStrokes() > strokes) {
                    best.setStrokes(strokes);
                    best.setTime(new Date());
                    plugin.getDatabase().update(best);
                } else {
                    return;
                }
                if (plugin.isEnabled()) {
                    Bukkit.getScheduler().runTask(plugin, () -> announcePersonalBest(gp, strokes, best == null));
                }
            });
        final Component term = GolfScoringTerm.getComponent(strokes, par);
        final Component message = textOfChildren(
            text(gp.getName(), WHITE),
            text(" completed ", GRAY),
            text(buildWorld.getName(), WHITE),
            text(" in ", GRAY),
            text(strokes, WHITE),
            text(" strokes on a ", GRAY),
            text("par-" + par, WHITE),
            text(": "),
            term
        );
        for (Player p : getPresentPlayers()) {
            p.sendMessage(empty());
            p.sendMessage(message);
            p.sendMessage(empty());
        }
        final Player player = gp.getPlayer();
        if (player != null) {
            player.showTitle(
                title(
                    term,
                    textOfChildren(
                        text("Hole: ", GRAY),
                        text(strokes, WHITE),
                        text(" (Par ", GRAY),
                        text(par, WHITE),
                        text(") | ", GRAY),
                        text(gp.getPerformanceString(), WHITE)
                    ),
                    times(
                        Duration.ofSeconds(1),
                        Duration.ofSeconds(3),
                        Duration.ofSeconds(1)
                    )
                )
            );
            player.playSound(player, Sound.UI_TOAST_CHALLENGE_COMPLETE, SoundCategory.MASTER, 1f, 2f);
            player.sendMessage(textOfChildren(Mytems.MASTER_FINDER, text(" Use your Ball Compass to spectate", GREEN, BOLD)));
        }
        for (int i = 0; i < 3; i += 1) {
            Fireworks.spawnFirework(holeLocation);
        }
    }

    private void announcePersonalBest(final GamePlayer gp, final int strokes, final boolean first) {
        if (world != null && globalBest > 0 && strokes < globalBest) {
            globalBest = strokes;
            final Component message = textOfChildren(
                Mytems.GOLD_MEDAL,
                text(" " + gp.getName(), GREEN),
                text(" got a new best of all time: ", WHITE),
                text(strokes, GREEN)
            );
            for (Player player : getPresentPlayers()) {
                player.sendMessage(message);
            }
            return;
        }
        if (world != null && globalBest == 0) {
            globalBest = strokes;
        }
        final Player player = gp.getPlayer();
        if (player == null) return;
        player.sendMessage(
            textOfChildren(
                first ? empty() : Mytems.GOLD_MEDAL,
                text(first ? "First personal best on " : " New personal best on ", WHITE),
                text(buildWorld.getName(), GREEN),
                text(": ", WHITE),
                text(strokes, GREEN)
            )
        );
    }

    private Vector getAimDirection(final Player player, final SulfurCube ball) {
        final RayTraceResult rayTrace = rayTraceBall(player, ball);
        if (rayTrace == null) return null;
        final Vector hitPoint = rayTrace.getHitPosition();
        final BoundingBox box = ball.getBoundingBox();
        final double hitHeight = (hitPoint.getY() - box.getMinY()) / box.getHeight();
        final double loft = Math.toRadians(Math.clamp(45.0 - 55.0 * hitHeight, 0.0, 40.0));
        final Vector awayFromHit = box.getCenter().subtract(hitPoint).setY(0.0);
        final Vector direction;
        if (awayFromHit.lengthSquared() < 1.0e-8) {
            final Location facing = player.getEyeLocation();
            facing.setPitch(0.0f);
            direction = facing.getDirection();
        } else {
            direction = awayFromHit.normalize();
        }
        return direction.multiply(Math.cos(loft)).setY(Math.sin(loft));
    }

    private Vector getBallVelocity(final Vector direction, final Stroke stroke, final float pitch) {
        return direction.clone().multiply(stroke.getPower(pitch) * Stroke.MAX_SPEED);
    }

    private void ensureBall(final GamePlayer gp) {
        if (gp.getBall() != null && gp.getBall().isValid()) return;
        gp.setBall(world.spawn(gp.getBallLocation(), SulfurCube.class, ball -> {
                ball.setAdult();
                ball.getAttribute(Attribute.SCALE).setBaseValue(gp.getStrokeCount() == 0 ? BALL_SCALE : PUTTING_SCALE);
                if (gp.getStrokeCount() > 0) resizeBall(ball, gp.getBallLocation());
                ball.setCollidable(false);
                ball.setInvulnerable(true);
                ball.setSilent(true);
                ball.setGravity(false);
                ball.setEquipped(new ItemStack(gp.getBallMaterial()));
                Entities.setTransient(ball);
            }));
    }

    double getBallScale(final Location location) {
        return holeLocation.distanceSquared(location) <= PUTTING_DISTANCE_SQUARED ? PUTTING_SCALE : BALL_SCALE;
    }

    private void resizeBall(final SulfurCube ball, final Location location) {
        final AttributeInstance scale = ball.getAttribute(Attribute.SCALE);
        final double desiredScale = getBallScale(location);
        if (BallPreview.resize(world, ball.getBoundingBox(), scale.getBaseValue(), desiredScale)) {
            scale.setBaseValue(desiredScale);
        }
    }

    private boolean canEquipBallMaterial(final Material material) {
        final ItemType itemType = material.asItemType();
        return material != Material.TNT && material != Material.MAGMA_BLOCK && itemType != null
            && RegistryAccess.registryAccess().getRegistry(RegistryKey.ITEM).getTag(ItemTypeTagKeys.SULFUR_CUBE_SWALLOWABLE)
            .contains(TypedKey.create(RegistryKey.ITEM, itemType.key()));
    }

    private void removeBall(final GamePlayer gp) {
        if (gp.getBall() == null) return;
        gp.getBall().remove();
        gp.setBall(null);
    }

    public boolean isGolfBall(final Entity entity) {
        if (!(entity instanceof SulfurCube)) return false;
        for (GamePlayer gp : players.values()) {
            if (entity.equals(gp.getBall())) return true;
        }
        return false;
    }

    private void tickBall(final GamePlayer gp, final Player player) {
        final SulfurCube ball = gp.getBall();
        if (ball == null || !ball.isValid()) {
            resetBall(gp, player, "Ball lost");
            return;
        }
        final Location location = ball.getLocation();
        final Location previous = gp.getLastFlightLocation();
        final Vector movement = location.toVector().subtract(previous.toVector());
        if (BallPreview.crosses(holeArea, previous.toVector(), movement)) {
            finishHole(gp, location);
            return;
        }
        if (location.getY() <= world.getMinHeight() || ball.isInWater() || ball.isInLava() || isInDeadZone(Vec3i.of(location))) {
            recordContactBeforeHazard(gp, location, movement, ball.getBoundingBox());
            resetBall(gp, player, "Ball landed in a hazard");
            return;
        }
        if (now.isAfter(gp.getFlightStart().plusSeconds(25))) {
            resetBall(gp, player, "Ball did not settle");
            return;
        }
        if (gp.getBallCamera() != null) {
            if (player.getGameMode() == GameMode.SPECTATOR && ball.equals(player.getSpectatorTarget())) {
                orientBallCamera(ball, movement);
            } else {
                leaveBallCamera(player, true);
            }
        }
        ball.getChunk().addPluginChunkTicket(plugin);
        resizeBall(ball, location);
        gp.setLastFlightLocation(location);
        if (!Vec3i.of(previous).equals(Vec3i.of(location))) updateBallCompass(player, gp);
        final BoundingBox bounds = ball.getBoundingBox();
        final Block support = BallPreview.findSupport(world, bounds);
        if (support != null && (ball.isOnGround() || Math.abs(movement.getY()) < 0.04)) {
            recordGroundContact(gp, ball.getLocation(), bounds);
        }
        if (support != null && movement.lengthSquared() < 0.0004 && ball.getVelocity().lengthSquared() < 0.01) {
            gp.setSettledTicks(gp.getSettledTicks() + 1);
            if (gp.getSettledTicks() < 5) return;
            final Material material = support.getType();
            gp.setPreviousBallMaterial(gp.getBallMaterial());
            if (canEquipBallMaterial(material)) {
                gp.setBallMaterial(material);
                ball.setEquipped(new ItemStack(material));
            }
            gp.setPreviousBallLocation(gp.getBallLocation());
            gp.setBallLocation(location);
            gp.setLastGroundContact(null);
            ball.setGravity(false);
            ball.setVelocity(new Vector());
            gp.setDistance(Vec3i.of(location).toVec2i().roundedDistance(holeArea.getCenter().toVec2i()));
            gp.setState(GamePlayer.State.WAIT);
            gp.setWaitingSince(now);
            returnPlayerToBall(player, location);
            updateBallCompass(player, gp);
        } else {
            gp.setSettledTicks(0);
            if (support == null) {
                final Vector velocity = ball.getVelocity();
                applyWeather(velocity, gp);
                ball.setVelocity(velocity);
            }
        }
    }

    void recordBounce(final SulfurCube ball) {
        if (!ball.isOnGround() || ball.isInWater() || ball.isInLava()) return;
        for (GamePlayer gp : players.values()) {
            if (gp.getState() == GamePlayer.State.FLIGHT && ball.equals(gp.getBall())) {
                final BoundingBox bounds = ball.getBoundingBox();
                final Block support = BallPreview.findSupport(world, bounds);
                if (support != null) recordGroundContact(gp, ball.getLocation(), bounds);
                return;
            }
        }
    }

    private void recordContactBeforeHazard(final GamePlayer gp, final Location location, final Vector movement, final BoundingBox bounds) {
        final double distance = movement.length();
        if (distance == 0.0 || distance > 4.0) return;
        final int samples = Math.max(2, (int) Math.ceil(distance / 0.1));
        for (int i = 1; i <= samples; i += 1) {
            final Vector offset = movement.clone().multiply(-(double) i / (double) samples);
            final Location candidate = location.clone().add(offset);
            final BoundingBox candidateBounds = bounds.clone().shift(offset);
            if (BallPreview.chunksLoaded(world, candidateBounds)
                && BallPreview.findSupport(world, candidateBounds) != null
                && recordGroundContact(gp, candidate, candidateBounds)) {
                return;
            }
        }
    }

    private boolean recordGroundContact(final GamePlayer gp, final Location location, final BoundingBox bounds) {
        if (isSafeGroundContact(location, bounds)) {
            gp.setLastGroundContact(new GamePlayer.GroundContact(location, bounds));
            return true;
        }
        return false;
    }

    private boolean isSafeGroundContact(final Location location, final BoundingBox bounds) {
        if (location.getY() <= world.getMinHeight() || holeArea.contains(location)) return false;
        final BoundingBox interior = bounds.clone().expand(-0.0001);
        if (!BallPreview.chunksLoaded(world, interior) || Collision.collidesWithBlock(world, interior)) return false;
        for (Cuboid deadZone : deadZones) {
            if (deadZone.toBoundingBox().overlaps(interior)) return false;
        }
        final Vector min = interior.getMin();
        final Vector max = interior.getMax();
        for (int x = min.getBlockX(); x <= max.getBlockX(); x += 1) {
            for (int y = min.getBlockY(); y <= max.getBlockY(); y += 1) {
                for (int z = min.getBlockZ(); z <= max.getBlockZ(); z += 1) {
                    if (isWet(world.getBlockAt(x, y, z))) return false;
                }
            }
        }
        return true;
    }

    private static boolean isWet(final Block block) {
        return block.isLiquid() || block.getType() == Material.BUBBLE_COLUMN
            || block.getBlockData() instanceof Waterlogged waterlogged && waterlogged.isWaterlogged();
    }

    private void resetBall(final GamePlayer gp, final Player player, final String message) {
        final GamePlayer.GroundContact contact = gp.getLastGroundContact();
        gp.setLastGroundContact(null);
        boolean rescued = false;
        if (contact != null && BallPreview.chunksLoaded(world, contact.bounds())) {
            final Block support = BallPreview.findSupport(world, contact.bounds());
            if (support != null && isSafeGroundContact(contact.location(), contact.bounds())) {
                gp.setPreviousBallLocation(gp.getBallLocation());
                gp.setPreviousBallMaterial(gp.getBallMaterial());
                gp.setBallLocation(contact.location());
                gp.setDistance(Vec3i.of(contact.location()).toVec2i().roundedDistance(holeArea.getCenter().toVec2i()));
                rescued = true;
            }
        }
        returnPlayerToBall(player, gp.getBallLocation());
        removeBall(gp);
        gp.setState(GamePlayer.State.WAIT);
        gp.setWaitingSince(now);
        gp.setStrokeCooldown(now.plusSeconds(3));
        ensureBall(gp);
        updateBallCompass(player, gp);
        player.sendMessage(text(message + (rescued ? ". Ball rescued at its last safe ground contact." : ". Returning to your last lie."), RED));
    }

    private void updateVisibility() {
        final List<Player> present = getPresentPlayers();
        final Set<UUID> aiming = new HashSet<>();
        for (Player viewer : present) {
            final GamePlayer gp = getGamePlayer(viewer);
            if (gp == null || gp.getState() != GamePlayer.State.STROKE) continue;
            final UUID id = viewer.getUniqueId();
            aiming.add(id);
            final Set<Entity> hidden = hiddenEntities.computeIfAbsent(id, key -> new HashSet<>());
            final Set<Entity> nearby = new HashSet<>();
            final Location location = viewer.getLocation();
            for (Player other : present) {
                if (!viewer.equals(other) && location.distanceSquared(other.getLocation()) < 144.0) nearby.add(other);
            }
            for (GamePlayer other : players.values()) {
                final SulfurCube ball = other.getBall();
                if (other != gp && ball != null && ball.isValid() && location.distanceSquared(ball.getLocation()) < 144.0) nearby.add(ball);
            }
            hidden.removeIf(entity -> {
                    if (nearby.contains(entity)) return false;
                    viewer.showEntity(plugin, entity);
                    return true;
                });
            for (Entity entity : nearby) {
                if (hidden.add(entity)) viewer.hideEntity(plugin, entity);
            }
        }
        hiddenEntities.keySet().removeIf(id -> {
                if (aiming.contains(id)) return false;
                revealEntities(id, hiddenEntities.get(id));
                return true;
            });
    }

    private void clearVisibility() {
        hiddenEntities.forEach(this::revealEntities);
        hiddenEntities.clear();
    }

    private void revealEntities(final UUID id, final Set<Entity> entities) {
        final Player viewer = Bukkit.getPlayer(id);
        if (viewer == null) return;
        for (Entity entity : entities) {
            viewer.showEntity(plugin, entity);
        }
    }

    public void onPlayerHud(PlayerHudEvent event) {
        final List<Component> sidebar = new ArrayList<>();
        final GamePlayer gp = getGamePlayer(event.getPlayer());
        sidebar.add(textOfChildren(text(tiny("playing "), GRAY), text(totalNotFinished, WHITE), text("/", DARK_GRAY), text(totalPlaying, WHITE)));
        if (gp != null && gp.isPlaying()) {
            final int strokes = gp.getStrokeCount();
            sidebar.add(
                textOfChildren(
                    text(tiny("score "), GRAY),
                    text(strokes, WHITE),
                    text(tiny(" (par "), GRAY),
                    text(par, WHITE),
                    text(")", GRAY)
                )
            );
            sidebar.add(
                textOfChildren(
                    text(tiny("max "), GRAY),
                    text(maxStrokes, WHITE)
                )
            );
            if (!gp.isFinished()) {
                final Location playerEyeLocation = event.getPlayer().getEyeLocation();
                final Location directionLocation = new Location(world, 0, 0, 0);
                directionLocation.setDirection(holeLocation.toVector().subtract(playerEyeLocation.toVector()));
                final Unicode holeArrow = Yaw.yawToArrow(directionLocation.getYaw() - playerEyeLocation.getYaw());
                sidebar.add(
                    textOfChildren(
                        text(tiny("hole "), GRAY),
                        text(gp.getDistance(), WHITE),
                        text(tiny("m"), DARK_GRAY),
                        text(" " + holeArrow.getString(), WHITE)
                    )
                );
            }
            switch (gp.getState()) {
            case WAIT:
                event.bossbar(PlayerHudPriority.HIGH, text("Get Ready", GRAY), BossBar.Color.WHITE, BossBar.Overlay.PROGRESS, 0f);
                break;
            case STROKE:
                final Stroke stroke = gp.getStroke();
                final Component turn;
                if (stroke.getAimDirection() == null) {
                    sidebar.add(textOfChildren(Mytems.MOUSE_LEFT, text(" Lock Aim", WHITE)));
                    turn = text("Aim at your ball", GREEN);
                } else {
                    sidebar.add(text("Look up/down for power", GRAY));
                    sidebar.add(textOfChildren(Mytems.MOUSE_LEFT, text(" Shoot", WHITE)));
                    sidebar.add(textOfChildren(Mytems.MOUSE_RIGHT, text(" Re-aim", WHITE)));
                    final long powerPercent = Math.round(stroke.getPower(event.getPlayer().getPitch()) * 100.0);
                    turn = textOfChildren(
                        text("Power ", GRAY),
                        text(powerPercent + "%", GREEN)
                    );
                }
                event.bossbar(PlayerHudPriority.HIGH, turn, BossBar.Color.GREEN, BossBar.Overlay.NOTCHED_20, gp.getStrokeProgress());
                break;
            case FLIGHT:
                event.bossbar(PlayerHudPriority.HIGH, text("Look at It Go!", GREEN), BossBar.Color.WHITE, BossBar.Overlay.PROGRESS, 1f);
                break;
            default: break;
            }
        }
        if (gp != null && gp.isPlaying() && !gp.isFinished()) {
            final Unicode arrow = Yaw.yawToArrow(Location.normalizeYaw(gp.getWindLocation().getYaw() - event.getPlayer().getYaw()));
            sidebar.add(textOfChildren(text(tiny("wind "), GRAY), gp.getWindComponent(), text(" " + arrow.getString(), WHITE)));
            sidebar.add(textOfChildren(text(tiny("ball "), GRAY), Component.translatable(gp.getBallMaterial().translationKey())));
        }
        if (state == State.END) {
            sidebar.add(textOfChildren(text(tiny("game over "), GRAY), text(endSeconds, WHITE)));
            event.bossbar(PlayerHudPriority.HIGH, text("Game Over", RED), BossBar.Color.RED, BossBar.Overlay.NOTCHED_20, endProgress);
        }
        sidebar.addAll(scoreLines);
        event.sidebar(PlayerHudPriority.HIGH, sidebar);
    }

    public void onMagicMapCursor(MagicMapCursorEvent event) {
        if (holeLocation != null) {
            event.addCursor(MapCursor.Type.BANNER_WHITE, holeLocation, text("hole"));
        }
        final GamePlayer gp = getGamePlayer(event.getPlayer());
        if (gp != null && gp.isPlaying()) {
            event.addCursor(MapCursor.Type.PLAYER_OFF_LIMITS, getCurrentBallLocation(gp), text("ball"));
        }
    }

    public void onPlayerUseCompass(Player player) {
        final GamePlayer gp = getGamePlayer(player);
        if (gp == null || !gp.isPlaying() || gp.isFinished() || gp.isDisqualified() || gp.isObsolete()) {
            player.setGameMode(GameMode.SPECTATOR);
        } else {
            teleport(player, directAtHole(getCurrentBallLocation(gp).add(0.0, 1.0, 0.0)));
        }
        player.playSound(player, Sound.ENTITY_ENDERMAN_TELEPORT, SoundCategory.MASTER, 1f, 1f);
    }

    public void onPlayerUseMulligan(Player player) {
        final GamePlayer gp = getGamePlayer(player);
        if (gp == null || !gp.isPlaying() || gp.isFinished()) return;
        if (gp.getState() != GamePlayer.State.STROKE) {
            player.sendMessage(text("Please wait your turn", DARK_RED));
            player.playSound(player, Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 1f, 0.5f);
            return;
        }
        if (gp.getPreviousBallLocation() == null) {
            player.sendMessage(text("You cannot go back", DARK_RED));
            player.playSound(player, Sound.UI_BUTTON_CLICK, SoundCategory.MASTER, 1f, 0.5f);
            return;
        }
        gp.setStroke(null);
        gp.clearPreviewEntities();
        removeBall(gp);
        gp.setBallLocation(gp.getPreviousBallLocation());
        gp.setBallMaterial(gp.getPreviousBallMaterial());
        gp.setDistance(Vec3i.of(gp.getBallLocation()).toVec2i().roundedDistance(holeArea.getCenter().toVec2i()));
        gp.setPreviousBallLocation(null);
        gp.setState(GamePlayer.State.WAIT);
        gp.setWaitingSince(now);
        player.playSound(player, Sound.ITEM_LEAD_BREAK, SoundCategory.MASTER, 1f, 0.75f);
    }

    public ItemStack makeBallCompass() {
        final ItemStack item = new ItemStack(Material.COMPASS);
        item.setData(DataComponentTypes.LODESTONE_TRACKER, lodestoneTracker().tracked(true).location(teeVector.toCenterLocation(world)));
        item.setData(DataComponentTypes.CUSTOM_NAME, text("Ball Compass", LIGHT_PURPLE));
        final List<Component> lore = List.of(
            text(tiny("Always points to your"), GRAY).decoration(ITALIC, false),
            text(tiny("ball, even in flight."), GRAY).decoration(ITALIC, false),
            empty(),
            textOfChildren(Mytems.MOUSE_RIGHT, text(" Teleport", GRAY)).decoration(ITALIC, false)
        );
        item.setData(DataComponentTypes.LORE, lore(lore));
        item.setData(DataComponentTypes.ITEM_MODEL, Mytems.MASTER_FINDER.getNamespacedKey());
        return item;
    }

    private Location getCurrentBallLocation(final GamePlayer gp) {
        final SulfurCube ball = gp.getBall();
        return ball != null && ball.isValid() ? ball.getLocation() : gp.getBallLocation().clone();
    }

    public void updateBallCompass(final Player player, final GamePlayer gp) {
        final Location location = getCurrentBallLocation(gp);
        for (ItemStack item : player.getInventory()) {
            if (item == null || item.getType() != Material.COMPASS) continue;
            item.setData(DataComponentTypes.LODESTONE_TRACKER, lodestoneTracker().tracked(false).location(location));
        }
    }

    public ItemStack makeMulliganItem() {
        final ItemStack item = new ItemStack(Material.ARROW);
        item.setData(DataComponentTypes.CUSTOM_NAME, text("Mulligan", DARK_RED));
        final List<Component> lore = List.of(
            text(tiny("Put the ball back to"), GRAY).decoration(ITALIC, false),
            text(tiny("where it was before"), GRAY).decoration(ITALIC, false),
            text(tiny("the previous stroke."), GRAY).decoration(ITALIC, false),
            empty(),
            textOfChildren(Mytems.MOUSE_RIGHT, text(" Do-Over", GRAY)).decoration(ITALIC, false)
        );
        item.setData(DataComponentTypes.LORE, lore(lore));
        item.setData(DataComponentTypes.ITEM_MODEL, Mytems.REDO.getNamespacedKey());
        return item;
    }

    public boolean determineWinners() {
        final List<GamePlayer> finishers = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            if (gp.isFinished()) finishers.add(gp);
        }
        if (finishers.isEmpty()) return false;
        finishers.sort(Comparator.comparing(GamePlayer::getStrokeCount));
        final int minStrokeCount = finishers.get(0).getStrokeCount();
        final List<GamePlayer> winners = new ArrayList<>();
        for (GamePlayer gp : finishers) {
            if (gp.getStrokeCount() == minStrokeCount) {
                winners.add(gp);
            }
            log("Final Strokes: " + gp.getStrokeCount() + " " + gp.getName());
        }
        winners.sort(Comparator.comparing(GamePlayer::getName));
        // Announce
        if (!singleplayer) {
            final List<Component> winnerNames = new ArrayList<>(winners.size());
            for (GamePlayer gp : winners) winnerNames.add(text(gp.getName(), WHITE));
            final Component announcement;
            final Title title;
            if (winnerNames.size() == 1) {
                announcement = textOfChildren(winnerNames.get(0), text(" wins the game!", GREEN));
                title = title(winnerNames.get(0),
                              text("Wins the Game!", GREEN),
                              times(Duration.ofSeconds(1),
                                    Duration.ofSeconds(4),
                                    Duration.ofSeconds(1)));
            } else {
                announcement = join(JoinConfiguration.builder()
                                    .separator(text(", ", GREEN))
                                    .lastSeparator(text(" and ", GREEN))
                                    .suffix(text(" win the game!", GREEN)),
                                    winnerNames);
                title = title(text("Winners", GREEN),
                              join(separator(space()), winnerNames),
                              times(Duration.ofSeconds(1),
                                    Duration.ofSeconds(3),
                                    Duration.ofSeconds(1)));
            }
            for (Player player : getPresentPlayers()) {
                player.sendMessage(empty());
                player.sendMessage(announcement);
                player.sendMessage(empty());
                player.showTitle(title);
                player.playSound(player, Sound.ENTITY_ENDER_DRAGON_DEATH, 0.5f, 2f);
            }
        }
        // Call event
        final MinigameMatchCompleteEvent event = new MinigameMatchCompleteEvent(MinigameMatchType.ENDERGOLF);
        for (GamePlayer gp : finishers) event.addPlayerUuid(gp.getUuid());
        for (GamePlayer gp : winners) event.addWinnerUuid(gp.getUuid());
        event.callEvent();
        // Event
        if (plugin.getSaveTag().isEvent()) {
            // Bonus: 10, 7, 4, 1
            int bonus = 10;
            int lastStrokes = finishers.get(0).getStrokeCount();
            final List<String> commandNames = new ArrayList<>();
            for (GamePlayer gp : finishers) {
                commandNames.add(gp.getName());
                plugin.getSaveTag().addScore(gp.getUuid(), 1);
                if (lastStrokes != gp.getStrokeCount()) {
                    bonus -= 3;
                    lastStrokes = gp.getStrokeCount();
                }
                if (bonus > 0) {
                    log("Bonus score: " + bonus + " " + gp.getName());
                    plugin.getSaveTag().addScore(gp.getUuid(), bonus);
                }
            }
            plugin.saveSaveTag();
            plugin.computeHighscore();
            final String command = "ml add " + String.join(" ", commandNames);
            log("Issuing console command: " + command);
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
        }
        // End
        return true;
    }

    public void buildScoreLines() {
        final List<GamePlayer> gps = new ArrayList<>();
        for (GamePlayer gp : players.values()) {
            if (gp.isFinished()) gps.add(gp);
        }
        gps.sort(Comparator.comparing(GamePlayer::getStrokeCount));
        int rank = 0;
        int lastStrokes = -1;
        scoreLines = new ArrayList<>();
        for (GamePlayer gp : gps) {
            final int strokes = gp.getStrokeCount();
            if (lastStrokes != strokes) {
                rank += 1;
                lastStrokes = strokes;
            }
            scoreLines.add(
                textOfChildren(
                    Glyph.toComponent("" + rank),
                    text(subscript(strokes), GRAY),
                    space(),
                    text(gp.getName(), WHITE)
                )
            );
        }
    }

    public void quit(Player player) {
        leaveBallCamera(player, false);
        final GamePlayer gp = getGamePlayer(player);
        if (gp != null && gp.isPlaying() && !gp.isFinished()) {
            switch (state) {
            case COUNTDOWN:
            case PLAY:
                gp.setPlaying(false);
                if (gp.getState() == GamePlayer.State.STROKE) {
                    gp.setStroke(null);
                }
                removeBall(gp);
                gp.clearPreviewEntities();
                gp.setState(GamePlayer.State.SPECTATE);
                break;
            case END: break;
            default: break;
            }
        }
        plugin.getLobby().warp(player);
    }

    public boolean tryToSpawnCoin(GamePlayer gamePlayer, Player player) {
        if (safeCoinVectors.isEmpty()) return false;
        final Vec3i base = safeCoinVectors.get(random.nextInt(safeCoinVectors.size()));
        Block block = base.add(random.nextInt(33) - 16, 0, random.nextInt(33) - 16).toBlock(world);
        // Up while block is "empty"
        while (block.getY() < world.getMaxHeight() && !block.getCollisionShape().getBoundingBoxes().isEmpty()) {
            block = block.getRelative(0, 1, 0);
        }
        // Down while block is "not empty"
        while (block.getY() > world.getMinHeight() && block.getCollisionShape().getBoundingBoxes().isEmpty()) {
            block = block.getRelative(0, -1, 0);
        }
        if (block.isEmpty() || block.isLiquid()) return false;
        if (block.getType() == Material.BARRIER) return false;
        if (isInDeadZone(Vec3i.of(block).add(0, 1, 0)) || block.getBlockData() instanceof Waterlogged waterlogged && waterlogged.isWaterlogged()) return false;
        if (block.getRelative(0, 1, 0).isLiquid()) return false;
        final Vec3i result = Vec3i.of(block).add(0, 1, 0);
        if (!gamePlayer.spawnCoin(result, player)) return false;
        log("Spawned coin for " + player.getName() + " at " + result);
        return true;
    }

    private RayTraceResult rayTraceBall(final Player player, final SulfurCube ball) {
        final Location eye = player.getEyeLocation();
        final BoundingBox box = ball.getBoundingBox();
        if (box.contains(eye.toVector())) return null;
        return box.rayTrace(eye.toVector(), eye.getDirection(), 10.0);
    }

    public boolean isInDeadZone(Vec3i vec) {
        for (Cuboid deadZone : deadZones) {
            if (deadZone.contains(vec)) return true;
        }
        return false;
    }
}
