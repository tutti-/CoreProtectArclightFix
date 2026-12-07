package dev.muse.coreprotectarclightfix;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Arclight が BlockPlaceEvent の replacedBlockState に「置いたブロック自身」を
 * 渡してしまうバグの補正プラグイン。
 *
 * このバグがあると CoreProtect が設置を「壊した→置いた」と記録し、
 * ロールバックが効かなくなる。CoreProtect (MONITOR) が読む前に、
 * replacedBlockState を実際の設置前状態へ差し替える。
 *
 * イベントのキャンセルは一切しない。補正に失敗しても設置は通常通り行われる。
 */
public final class CoreProtectArclightFix extends JavaPlugin implements Listener {

    /** 設置前状態の記録を保持する時間 (ms)。右クリックから設置までは通常同tick。 */
    private static final long RECORD_TTL_MS = 5_000L;

    private record BlockKey(String world, int x, int y, int z) {
        static BlockKey of(Block block) {
            return new BlockKey(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
        }

        static BlockKey of(Location loc) {
            return new BlockKey(loc.getWorld().getName(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
        }
    }

    private record Entry(BlockState state, long recordedAt) {
    }

    private final Map<UUID, Map<BlockKey, Entry>> records = new HashMap<>();

    private Field replacedStateField;
    private Field multiStatesField;
    private boolean reflectionBroken;
    private boolean reflectionWarned;

    @Override
    public void onEnable() {
        try {
            replacedStateField = BlockPlaceEvent.class.getDeclaredField("replacedBlockState");
            replacedStateField.setAccessible(true);
            multiStatesField = BlockMultiPlaceEvent.class.getDeclaredField("states");
            multiStatesField.setAccessible(true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            reflectionBroken = true;
            getLogger().warning("replacedBlockState フィールドにアクセスできないため補正を無効化します: " + e);
        }
        getServer().getPluginManager().registerEvents(this, this);
        getLogger().info("有効化しました。Arclight の replacedBlockState バグを補正します。");
    }

    /**
     * 設置直前の右クリックで、設置先候補 (クリックしたブロック自体と、
     * クリック面の先のブロック) の設置前状態を記録しておく。
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        Block clicked = event.getClickedBlock();
        if (clicked == null || event.getBlockFace() == null) {
            return;
        }
        try {
            long now = System.currentTimeMillis();
            Map<BlockKey, Entry> map = records.computeIfAbsent(event.getPlayer().getUniqueId(), k -> new HashMap<>());
            purge(map, now);
            // 置き換え可能ブロック (草・雪・水など) への設置と、ハーフブロック合体は
            // クリックしたブロック自体が設置先になる。面の先も候補として両方記録する。
            map.put(BlockKey.of(clicked), new Entry(clicked.getState(), now));
            Block relative = clicked.getRelative(event.getBlockFace());
            map.put(BlockKey.of(relative), new Entry(relative.getState(), now));
        } catch (RuntimeException e) {
            // 記録に失敗しても設置自体には影響させない
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onPlace(BlockPlaceEvent event) {
        if (reflectionBroken || event instanceof BlockMultiPlaceEvent) {
            return;
        }
        try {
            BlockState replaced = event.getBlockReplacedState();
            // バグの署名: 置き換え前が置いたブロックと同じ種類になっている。
            // Arclight 側で直れば通常は空気等になり、ここでは何もしない。
            if (replaced == null || replaced.getType() != event.getBlockPlaced().getType()) {
                return;
            }
            BlockState correct = recordedState(event.getPlayer().getUniqueId(), event.getBlockPlaced());
            if (correct == null) {
                correct = airState(event.getBlockPlaced());
            }
            replacedStateField.set(event, correct);
        } catch (ReflectiveOperationException | RuntimeException e) {
            onReflectionFailure(e);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onMultiPlace(BlockMultiPlaceEvent event) {
        if (reflectionBroken) {
            return;
        }
        try {
            UUID playerId = event.getPlayer().getUniqueId();
            List<BlockState> states = event.getReplacedBlockStates();
            List<BlockState> fixed = new ArrayList<>(states.size());
            boolean changed = false;
            for (BlockState state : states) {
                BlockState correct = recordedState(playerId, state.getLocation());
                if (correct != null) {
                    fixed.add(correct);
                    changed = true;
                } else if (state.getType() == state.getLocation().getBlock().getType()
                        && state.getType() != Material.AIR) {
                    // 記録がなく、置き換え前が現在のブロックと同じ = バグの署名
                    fixed.add(airState(state));
                    changed = true;
                } else {
                    fixed.add(state);
                }
            }
            if (changed) {
                try {
                    for (int i = 0; i < fixed.size(); i++) {
                        states.set(i, fixed.get(i));
                    }
                } catch (UnsupportedOperationException e) {
                    multiStatesField.set(event, fixed);
                }
                // 継承側の replacedBlockState (states の先頭) も合わせて直す
                if (!fixed.isEmpty()) {
                    replacedStateField.set(event, fixed.get(0));
                }
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            onReflectionFailure(e);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        records.remove(event.getPlayer().getUniqueId());
    }

    private BlockState recordedState(UUID playerId, Block block) {
        return recordedState(playerId, block.getLocation());
    }

    private BlockState recordedState(UUID playerId, Location location) {
        Map<BlockKey, Entry> map = records.get(playerId);
        if (map == null) {
            return null;
        }
        purge(map, System.currentTimeMillis());
        Entry entry = map.get(BlockKey.of(location));
        return entry == null ? null : entry.state();
    }

    private void purge(Map<BlockKey, Entry> map, long now) {
        Iterator<Entry> it = map.values().iterator();
        while (it.hasNext()) {
            if (now - it.next().recordedAt() > RECORD_TTL_MS) {
                it.remove();
            }
        }
    }

    /** 指定ブロック位置の空気の BlockState スナップショットを作る。ワールドは変更しない。 */
    private BlockState airState(Block block) {
        return airState(block.getState());
    }

    private BlockState airState(BlockState base) {
        BlockState air = base.getLocation().getBlock().getState();
        air.setType(Material.AIR);
        air.setBlockData(Bukkit.createBlockData(Material.AIR));
        return air;
    }

    private void onReflectionFailure(Exception e) {
        reflectionBroken = true;
        if (!reflectionWarned) {
            reflectionWarned = true;
            getLogger().warning("補正に失敗したため以降は補正を無効化します (設置自体は通常通り行われます): " + e);
        }
    }
}
