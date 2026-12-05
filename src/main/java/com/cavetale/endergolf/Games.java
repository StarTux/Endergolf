package com.cavetale.endergolf;

import com.cavetale.afk.AFKPlugin;
import com.cavetale.core.event.minigame.MinigameMatchType;
import com.winthier.creative.vote.MapVote;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

@Getter
@RequiredArgsConstructor
public final class Games {
    private final EndergolfPlugin plugin;
    private BukkitTask task;
    private final Map<String, Game> worldGameMap = new HashMap<>();

    public void enable() {
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void disable() {
        MapVote.stop(MinigameMatchType.ENDERGOLF);
        if (task != null) {
            task.cancel();
            task = null;
        }
        for (Game game : List.copyOf(worldGameMap.values())) {
            game.disable();
        }
        worldGameMap.clear();
    }

    public boolean isEmpty() {
        return worldGameMap.isEmpty();
    }

    public Game getAnyGame() {
        return worldGameMap.values().iterator().next();
    }

    public void addAndEnable(Game game) {
        game.enable();
        worldGameMap.put(game.getWorldName(), game);
    }

    public void removeAndDisable(Game game) {
        worldGameMap.remove(game.getWorldName());
        game.disable();
    }

    public Game getGameIn(World world) {
        return worldGameMap.get(world.getName());
    }

    private void tick() {
        for (Game game : List.copyOf(worldGameMap.values())) {
            if (game.isFinished()) {
                removeAndDisable(game);
            } else {
                try {
                    game.tick();
                } catch (Exception e) {
                    plugin.getLogger().log(Level.SEVERE, "Ticking game " + game.getWorldName(), e);
                    removeAndDisable(game);
                }
            }
        }
        final boolean canStart = canStartMultiplayer(plugin.getLobby().getPlayers());
        if (MapVote.isActive(MinigameMatchType.ENDERGOLF)) {
            if (!canStart) {
                MapVote.stop(MinigameMatchType.ENDERGOLF);
            }
        } else if (canStart) {
            MapVote.start(MinigameMatchType.ENDERGOLF, mapVote -> {
                    mapVote.setTitle(plugin.getTitle());
                    mapVote.setCallback(mapVoteResult -> {
                            final List<Player> lobbyPlayers = plugin.getLobby().getPlayers();
                            if (!plugin.isEnabled() || MapVote.of(MinigameMatchType.ENDERGOLF) != mapVote || !canStartMultiplayer(lobbyPlayers)) {
                                mapVoteResult.delete();
                                return;
                            }
                            final Game game = new Game(plugin, mapVoteResult.getBuildWorldWinner());
                            for (Player player : lobbyPlayers) {
                                game.addPlayer(player);
                            }
                            game.setWorldAndEnable(mapVoteResult.getLocalWorldCopy());
                        });
                    mapVote.setLobbyWorld(plugin.getLobby().getWorld());
                });
        }
    }

    private boolean canStartMultiplayer(final List<Player> lobbyPlayers) {
        if (!isEmpty() || plugin.getSaveTag().isPause()) return false;
        int notAfk = 0;
        for (Player player : lobbyPlayers) {
            if (!AFKPlugin.isAfk(player) && ++notAfk >= 2) {
                return true;
            }
        }
        return false;
    }
}
