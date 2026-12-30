package de.Fyral.challange.challanges;

import de.Fyral.challange.Main;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;
import org.bukkit.block.data.BlockData;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockPhysicsEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

// Alle Bloecke ohne den gezogenen Anfangsbuchstaben verschwinden kurz. Wer danach auf keinem passenden Block steht, stirbt
public class LetterBlocks implements Listener {

    private static final int WARNING_SECONDS = 10;
    private static final int HIDE_TICKS = 5 * 20;
    private static final int RADIUS = 12;
    private static final int SEARCH_RADIUS = 8;
    // Nach dem Zurueckholen noch kurz schuetzen, weil Kies und Wasser erst ein paar Ticks spaeter reagieren
    private static final int SETTLE_TICKS = 10;
    private static final long MAX_NANOS_PER_TICK = 15_000_000L;

    private record Column(World world, int x, int z) {}

    private record HiddenBlock(int y, BlockData data) {}

    private boolean isActive = false;
    private int secondsUntilNextRound;
    private char letter = 0;
    private Phase phase;
    private BossBar bar;
    private final Random random = new Random();
    private final Map<Material, Character> letters = new EnumMap<>(Material.class);
    private final Set<Material> untouchable = EnumSet.of(Material.NETHER_PORTAL, Material.END_PORTAL, Material.END_GATEWAY,
            Material.MOVING_PISTON, Material.PISTON_HEAD);
    private final List<int[]> offsets = new ArrayList<>();

    public LetterBlocks() {
        loadLetters();
        for (int x = -RADIUS; x <= RADIUS; x++) {
            for (int z = -RADIUS; z <= RADIUS; z++) {
                if (x * x + z * z <= RADIUS * RADIUS) offsets.add(new int[]{x, z});
            }
        }
        offsets.sort(Comparator.comparingInt(offset -> offset[0] * offset[0] + offset[1] * offset[1]));

        secondsUntilNextRound = Main.getInstance().getConfig().getInt("state.letter_blocks.seconds", 0);
        if (secondsUntilNextRound <= 0) setRandomTime();
    }

    // Die Buchstaben stammen aus den Blocknamen, die Minecraft in dieser Sprache anzeigt
    private void loadLetters() {
        Main plugin = Main.getInstance();
        InputStream stream = plugin.getResource("letters/" + plugin.getConfig().getString("language", "de") + ".yml");
        if (stream == null) stream = plugin.getResource("letters/en.yml");
        YamlConfiguration file = YamlConfiguration.loadConfiguration(new InputStreamReader(stream, StandardCharsets.UTF_8));

        for (Material material : Material.values()) {
            if (material.isLegacy() || !material.isBlock() || material.isAir()) continue;
            letters.put(material, material.name().charAt(0));
            // Truhen und andere Bloecke mit Inhalt bleiben stehen, damit nie etwas verloren geht
            if (hasContent(material)) untouchable.add(material);
        }
        for (String key : file.getKeys(false)) {
            for (String name : file.getStringList(key)) {
                Material material = Material.getMaterial(name);
                if (material != null) letters.put(material, key.charAt(0));
            }
        }
    }

    private boolean hasContent(Material material) {
        try {
            return material.createBlockData().createBlockState() instanceof TileState;
        } catch (RuntimeException e) {
            // Im Zweifel stehen lassen, statt den Start des Plugins zu verhindern
            return true;
        }
    }

    public boolean isActive() { return isActive; }

    public void setActive(boolean active) {
        this.isActive = active;
        if (!active) stop();
    }

    public void tick() {
        if (!isActive || !Main.getInstance().isRunning() || phase != null) return;

        secondsUntilNextRound--;
        if (secondsUntilNextRound <= WARNING_SECONDS && letter == 0) {
            letter = pickLetter();
            if (letter == 0) {
                secondsUntilNextRound = WARNING_SECONDS + 20;
            } else {
                secondsUntilNextRound = WARNING_SECONDS;
                announceLetter();
            }
        }

        if (letter != 0) {
            if (secondsUntilNextRound <= 0) {
                phase = new Phase();
                setRandomTime();
            } else {
                showBar("messages.letterblocks.bar_warning", secondsUntilNextRound, (double) secondsUntilNextRound / WARNING_SECONDS, BarColor.YELLOW);
                for (Player player : players()) player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1f);
            }
        }
        saveState();
    }

    private void saveState() {
        Main.getInstance().getConfig().set("state.letter_blocks.seconds", secondsUntilNextRound);
    }

    private void setRandomTime() {
        secondsUntilNextRound = 120 + random.nextInt(121);
    }

    public void reset() {
        stop();
        setRandomTime();
        saveState();
    }

    // Holt alle versteckten Bloecke sofort zurueck, auch beim Herunterfahren
    public void stop() {
        if (phase != null) phase.abort();
        letter = 0;
        removeBar();
    }

    private List<Player> players() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.removeIf(player -> !Presents.canPlay(player));
        return players;
    }

    // Nur Buchstaben, zu denen jeder Spieler in der Naehe einen begehbaren Block hat. Sonst waere die Runde unschaffbar
    private char pickLetter() {
        Set<Character> possible = null;
        for (Player player : players()) {
            Set<Character> nearby = lettersNear(player);
            if (possible == null) possible = nearby;
            else possible.retainAll(nearby);
        }
        if (possible == null || possible.isEmpty()) return 0;
        return new ArrayList<>(possible).get(random.nextInt(possible.size()));
    }

    private Set<Character> lettersNear(Player player) {
        Set<Character> found = new TreeSet<>();
        Block center = player.getLocation().getBlock();
        for (int x = -SEARCH_RADIUS; x <= SEARCH_RADIUS; x++) {
            for (int z = -SEARCH_RADIUS; z <= SEARCH_RADIUS; z++) {
                for (int y = -5; y <= 2; y++) {
                    Block block = center.getRelative(x, y, z);
                    Material type = block.getType();
                    if (!type.isSolid() && type != Material.WATER) continue;
                    if (!isFree(block.getRelative(0, 1, 0)) || !isFree(block.getRelative(0, 2, 0))) continue;
                    found.add(letters.get(type));
                }
            }
        }
        return found;
    }

    private boolean isFree(Block block) {
        return block.isPassable() && !block.isLiquid();
    }

    private void announceLetter() {
        Main plugin = Main.getInstance();
        String title = withLetter("messages.letterblocks.title");
        String subtitle = withLetter("messages.letterblocks.subtitle");
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendTitle(title, subtitle, 5, 60, 10);
            player.sendMessage(withLetter("messages.letterblocks.warning").replace("%seconds%", String.valueOf(WARNING_SECONDS)));
            player.playSound(player.getLocation(), Sound.BLOCK_BELL_USE, 1f, 0.8f);
        }
    }

    private String withLetter(String path) {
        return Main.getInstance().getMessage(path).replace("%letter%", String.valueOf(letter));
    }

    private void showBar(String path, int seconds, double progress, BarColor color) {
        if (bar == null) bar = Bukkit.createBossBar("", color, BarStyle.SOLID);
        bar.setTitle(withLetter(path).replace("%time%", String.valueOf(seconds)));
        bar.setColor(color);
        bar.setProgress(Math.max(0, Math.min(1, progress)));
        for (Player player : Bukkit.getOnlinePlayers()) bar.addPlayer(player);
    }

    private void removeBar() {
        if (bar != null) bar.removeAll();
        bar = null;
    }

    private boolean isProtected(Block block) {
        return phase != null && phase.touched.contains(new Column(block.getWorld(), block.getX(), block.getZ()));
    }

    // Ohne Block-Updates bleibt alles Sichtbare haengen: Kies faellt nicht, Fackeln und Pflanzen fallen nicht ab
    @EventHandler
    public void onPhysics(BlockPhysicsEvent event) {
        if (isProtected(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler
    public void onFallingBlock(EntityChangeBlockEvent event) {
        if (event.getEntity() instanceof FallingBlock && isProtected(event.getBlock())) event.setCancelled(true);
    }

    @EventHandler
    public void onFlow(BlockFromToEvent event) {
        if (isProtected(event.getBlock()) || isProtected(event.getToBlock())) event.setCancelled(true);
    }

    @EventHandler
    public void onHangingBreak(HangingBreakEvent event) {
        if (event.getCause() != HangingBreakEvent.RemoveCause.ENTITY && isProtected(event.getEntity().getLocation().getBlock())) event.setCancelled(true);
    }

    // Wer mittendrin weit weg teleportiert wird, hatte keine Chance und ist fuer diese Runde raus
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (letter == 0 || !Presents.canPlay(event.getPlayer())) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getWorld().equals(to.getWorld()) && from.distanceSquared(to) <= RADIUS * RADIUS) return;

        if (phase != null) {
            phase.starts.remove(event.getPlayer().getUniqueId());
        } else {
            // Der Buchstabe wurde fuer die alte Umgebung gezogen, deshalb gleich einen neuen suchen
            letter = 0;
            removeBar();
            secondsUntilNextRound = WARNING_SECONDS + 20;
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (phase == null) return;
        // Sonst steckt man beim naechsten Join im Stein
        Location start = phase.starts.remove(event.getPlayer().getUniqueId());
        if (start != null) event.getPlayer().teleport(start);
    }

    private class Phase extends BukkitRunnable {

        private final Map<UUID, Location> starts = new HashMap<>();
        private final Map<Column, List<HiddenBlock>> hidden = new LinkedHashMap<>();
        private final Set<Column> touched = new HashSet<>();
        private int ticks = 0;
        private int settleTicks = SETTLE_TICKS;
        private boolean restoring = false;

        Phase() {
            for (Player player : players()) {
                player.leaveVehicle();
                starts.put(player.getUniqueId(), player.getLocation());
                player.playSound(player.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1f, 0.6f);
            }
            runTaskTimer(Main.getInstance(), 0L, 1L);
        }

        @Override
        public void run() {
            if (restoring) {
                if (restoreSome()) settle();
                return;
            }
            // Pause oder ein Tod beendet die Runde sofort
            if (!Main.getInstance().isRunning()) {
                stop();
                return;
            }

            hideSome();
            if (ticks % 20 == 0) {
                showBar("messages.letterblocks.bar_hidden", (HIDE_TICKS - ticks) / 20, 1 - (double) ticks / HIDE_TICKS, BarColor.RED);
            }
            if (++ticks > HIDE_TICKS) finishRound();
        }

        private List<Player> participants() {
            List<Player> participants = players();
            participants.removeIf(player -> !starts.containsKey(player.getUniqueId()));
            return participants;
        }

        // Von den Spielern nach aussen, ueber mehrere Ticks verteilt. Laeuft jemand weiter, kommen neue Saeulen dazu
        private void hideSome() {
            long deadline = System.nanoTime() + MAX_NANOS_PER_TICK;
            List<Player> participants = participants();
            for (int[] offset : offsets) {
                for (Player player : participants) {
                    Location location = player.getLocation();
                    Column column = new Column(player.getWorld(), location.getBlockX() + offset[0], location.getBlockZ() + offset[1]);
                    if (touched.contains(column) || !column.world().isChunkLoaded(column.x() >> 4, column.z() >> 4)) continue;
                    hide(column);
                    if (System.nanoTime() > deadline) return;
                }
            }
        }

        private void hide(Column column) {
            World world = column.world();
            List<HiddenBlock> blocks = new ArrayList<>();
            BlockData air = Material.AIR.createBlockData();
            int top = world.getHighestBlockYAt(column.x(), column.z(), HeightMap.WORLD_SURFACE);
            touched.add(column);
            hidden.put(column, blocks);
            for (int y = top; y >= world.getMinHeight(); y--) {
                Block block = world.getBlockAt(column.x(), y, column.z());
                Material type = block.getType();
                if (type.isAir() || hasLetter(type) || untouchable.contains(type)) continue;
                blocks.add(new HiddenBlock(y, block.getBlockData()));
                block.setBlockData(air, false);
            }
        }

        private void restore(Column column) {
            List<HiddenBlock> blocks = hidden.remove(column);
            if (blocks == null) return;
            // Von unten nach oben, damit Kies und Pflanzen gleich wieder ihren Boden haben
            for (int i = blocks.size() - 1; i >= 0; i--) {
                Block block = column.world().getBlockAt(column.x(), blocks.get(i).y(), column.z());
                // Was ein Spieler inzwischen hingebaut hat, bleibt stehen
                if (block.getType().isAir() || block.isLiquid()) block.setBlockData(blocks.get(i).data(), false);
            }
        }

        private boolean restoreSome() {
            long deadline = System.nanoTime() + MAX_NANOS_PER_TICK;
            for (Column column : new ArrayList<>(hidden.keySet())) {
                restore(column);
                if (System.nanoTime() > deadline) break;
            }
            return hidden.isEmpty();
        }

        private void settle() {
            if (settleTicks == SETTLE_TICKS) {
                for (Player player : participants()) liftOut(player);
            }
            if (--settleTicks <= 0) end();
        }

        private void finishRound() {
            restoring = true;
            removeBar();

            List<Player> losers = participants();
            losers.removeIf(this::isSafe);
            if (losers.isEmpty()) {
                for (Player player : participants()) {
                    player.sendMessage(withLetter("messages.letterblocks.survived"));
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.4f);
                }
            }
            for (Player player : losers) {
                Bukkit.broadcastMessage(withLetter("messages.letterblocks.died").replace("%player%", player.getName()));
            }
            // Der erste Tod beendet die Challenge und macht alle zu Zuschauern, weitere Tode braucht es dann nicht
            if (!losers.isEmpty()) losers.get(0).setHealth(0);

            for (Player player : participants()) {
                BoundingBox box = player.getBoundingBox();
                for (int x = floor(box.getMinX()) - 1; x <= floor(box.getMaxX()) + 1; x++) {
                    for (int z = floor(box.getMinZ()) - 1; z <= floor(box.getMaxZ()) + 1; z++) {
                        restore(new Column(player.getWorld(), x, z));
                    }
                }
                liftOut(player);
            }
        }

        // Etwas Spielraum nach unten, damit niemand stirbt, nur weil er im letzten Moment huepft
        private boolean isSafe(Player player) {
            BoundingBox box = player.getBoundingBox();
            for (int x = floor(box.getMinX()); x <= floor(box.getMaxX()); x++) {
                for (int z = floor(box.getMinZ()); z <= floor(box.getMaxZ()); z++) {
                    for (int y = floor(box.getMinY() - 1.5); y <= floor(box.getMaxY()); y++) {
                        if (hasLetter(player.getWorld().getBlockAt(x, y, z).getType())) return true;
                    }
                }
            }
            return false;
        }

        private boolean hasLetter(Material type) {
            Character first = letters.get(type);
            return first != null && first == letter;
        }

        // Wer tiefer gelandet ist, steckt nach dem Zurueckholen im Boden und kommt nach oben an die naechste freie Stelle
        private void liftOut(Player player) {
            if (!isStuck(player)) return;
            Location start = starts.get(player.getUniqueId());
            Location spot = player.getLocation();
            player.setFallDistance(0f);
            if (start.getWorld().equals(spot.getWorld())) {
                for (int y = spot.getBlockY() + 1; y <= start.getBlockY() + 3; y++) {
                    Block feet = spot.getWorld().getBlockAt(spot.getBlockX(), y, spot.getBlockZ());
                    if (!isFree(feet) || !isFree(feet.getRelative(0, 1, 0)) || !feet.getRelative(0, -1, 0).isSolid()) continue;
                    player.teleport(new Location(spot.getWorld(), feet.getX() + 0.5, y, feet.getZ() + 0.5, spot.getYaw(), spot.getPitch()));
                    return;
                }
            }
            player.teleport(start);
        }

        private boolean isStuck(Player player) {
            BoundingBox box = player.getBoundingBox().expand(-0.05);
            for (int x = floor(box.getMinX()); x <= floor(box.getMaxX()); x++) {
                for (int z = floor(box.getMinZ()); z <= floor(box.getMaxZ()); z++) {
                    for (int y = floor(box.getMinY()); y <= floor(box.getMaxY()); y++) {
                        Block block = player.getWorld().getBlockAt(x, y, z);
                        if (block.getType() == Material.LAVA) return true;
                        if (!block.isPassable() && block.getBoundingBox().overlaps(box)) return true;
                    }
                }
            }
            return false;
        }

        void abort() {
            for (Column column : new ArrayList<>(hidden.keySet())) restore(column);
            if (!restoring) {
                for (Player player : participants()) {
                    player.setFallDistance(0f);
                    player.teleport(starts.get(player.getUniqueId()));
                }
            }
            end();
        }

        private void end() {
            cancel();
            phase = null;
            letter = 0;
        }

        private int floor(double value) {
            return (int) Math.floor(value);
        }
    }
}
