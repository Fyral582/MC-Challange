package de.Fyral.challange.challanges;

import de.Fyral.challange.Main;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public class Presents implements Listener {

    private static final int FRAME_TICKS = 2;
    // Bewegungen werden nur alle paar Frames geschickt, der Client rechnet dazwischen selbst. Sonst fluten die Geschenke
    // die Verbindung mit Paketen
    private static final int FALL_STEP = 5;
    private static final int FALL_FRAMES = 35;
    private static final int SHAKE_FRAMES = 30;
    private static final int OPEN_STEP = 2;
    private static final int LID_FRAMES = 10;
    private static final int SHRINK_FRAMES = 6;
    private static final int DROP_HEIGHT = 12;
    private static final int FOLLOW_DISTANCE = 8;
    private static final int MAX_WAITING = 3;

    private static final Material[][] COLORS = {
            {Material.RED_CONCRETE, Material.GOLD_BLOCK},
            {Material.LIME_CONCRETE, Material.RED_CONCRETE},
            {Material.LIGHT_BLUE_CONCRETE, Material.WHITE_CONCRETE},
            {Material.WHITE_CONCRETE, Material.RED_CONCRETE},
            {Material.PURPLE_CONCRETE, Material.GOLD_BLOCK}
    };

    private boolean isActive = false;
    private int secondsUntilNextPresent;
    private final Random random = new Random();
    private final PresentLoot loot = new PresentLoot(this::dropPresent);
    private final List<Present> presents = new ArrayList<>();

    public Presents() {
        secondsUntilNextPresent = Main.getInstance().getConfig().getInt("state.presents.seconds", 0);
        if (secondsUntilNextPresent <= 0) setRandomTime();
    }

    public boolean isActive() { return isActive; }

    public void setActive(boolean active) {
        this.isActive = active;
        if (!active) clear();
    }

    public void tick() {
        if (!isActive || !Main.getInstance().isRunning()) return;

        secondsUntilNextPresent--;

        if (secondsUntilNextPresent <= 0) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (canPlay(player)) spawnPresent(player);
            }
            setRandomTime();
        }
        saveState();
    }

    private void saveState() {
        Main.getInstance().getConfig().set("state.presents.seconds", secondsUntilNextPresent);
    }

    private void setRandomTime() {
        secondsUntilNextPresent = 120 + random.nextInt(121);
    }

    public void reset() {
        clear();
        setRandomTime();
        saveState();
    }

    public void clear() {
        loot.cancelPending();
        for (Present present : new ArrayList<>(presents)) present.remove();
    }

    static boolean canPlay(Player player) {
        return player.isOnline() && !player.isDead()
                && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
    }

    private void spawnPresent(Player owner) {
        // Ungeoeffnete Geschenke bleiben, aber wer AFK ist, soll nicht unbegrenzt viele ansammeln
        long waiting = presents.stream().filter(present -> present.owner.equals(owner.getUniqueId())).count();
        if (waiting >= MAX_WAITING) return;
        dropPresent(owner);
    }

    private void dropPresent(Player owner) {
        presents.add(new Present(owner, findLandingSpot(owner)));
        owner.sendMessage(Main.getInstance().getMessage("messages.presents.incoming"));
        owner.playSound(owner.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1.6f);
    }

    // Nur Plaetze direkt neben dem Spieler, die er sieht. Sonst landet das Geschenk unter der Erde hinter einer Wand
    private Location findLandingSpot(Player player) {
        Block base = player.getLocation().getBlock();
        List<Location> spots = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int dy = 1; dy >= -2; dy--) {
                    Block feet = base.getRelative(dx, dy, dz);
                    if (!feet.isPassable() || feet.isLiquid() || !feet.getRelative(0, 1, 0).isPassable()
                            || !feet.getRelative(0, -1, 0).isSolid()) continue;
                    Location spot = feet.getLocation().add(0.5, 0, 0.5);
                    if (canSee(player, spot)) spots.add(spot);
                }
            }
        }
        // Im engen Schacht oder in der Luft bleibt nur der Platz des Spielers selbst
        if (spots.isEmpty()) return base.getLocation().add(0.5, 0, 0.5);
        Collections.shuffle(spots, random);
        return spots.get(0);
    }

    private boolean canSee(Player player, Location spot) {
        Location eye = player.getEyeLocation();
        Vector direction = spot.clone().add(0, 0.6, 0).toVector().subtract(eye.toVector());
        return player.getWorld().rayTraceBlocks(eye, direction, direction.length(), FluidCollisionMode.NEVER, true) == null;
    }

    private int freeHeightAbove(Location spot) {
        int height = 0;
        while (height < DROP_HEIGHT && spot.getBlock().getRelative(0, height + 2, 0).isPassable()) height++;
        return height;
    }

    @EventHandler
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        for (Present present : presents) {
            if (!present.hitbox.equals(event.getRightClicked())) continue;
            event.setCancelled(true);
            if (isActive && Main.getInstance().isRunning() && canPlay(event.getPlayer())) present.open(event.getPlayer());
            return;
        }
    }

    private enum State { FALLING, WAITING, OPENING }

    private record Part(BlockDisplay display, float width, float height, float depth,
                        float x, float y, float z, boolean lid) {}

    private class Present extends BukkitRunnable {

        private final UUID owner;
        private final Material[] colors = COLORS[random.nextInt(COLORS.length)];
        private final List<Part> parts = new ArrayList<>();
        private final int dropHeight;
        private Location location;
        private Interaction hitbox;
        private TextDisplay label;

        private State state = State.FALLING;
        private int frame = 0;
        private float yaw = 0;
        private UUID opener;

        Present(Player owner, Location location) {
            this.owner = owner.getUniqueId();
            // In Hoehlen nur ab der Decke fallen lassen, sonst steckt das Geschenk erst im Stein
            this.dropHeight = freeHeightAbove(location);
            build(location);
            render(0, dropHeight, 1f, 0f, 0f, 0f);
            runTaskTimer(Main.getInstance(), 1L, FRAME_TICKS);
        }

        private void build(Location location) {
            this.location = location;
            World world = location.getWorld();

            // Kiste mit Schleifenband
            addPart(colors[0], 0.9f, 0.7f, 0.9f, 0, 0, 0, false);
            addPart(colors[1], 0.2f, 0.71f, 0.92f, 0, 0, 0, false);
            addPart(colors[1], 0.92f, 0.71f, 0.2f, 0, 0, 0, false);
            // Deckel mit Schleife, springt beim Oeffnen weg
            addPart(colors[0], 1f, 0.2f, 1f, 0, 0.7f, 0, true);
            addPart(colors[1], 0.2f, 0.21f, 1.02f, 0, 0.7f, 0, true);
            addPart(colors[1], 1.02f, 0.21f, 0.2f, 0, 0.7f, 0, true);
            addPart(colors[1], 0.26f, 0.2f, 0.14f, -0.17f, 0.9f, 0, true);
            addPart(colors[1], 0.26f, 0.2f, 0.14f, 0.17f, 0.9f, 0, true);
            addPart(colors[1], 0.12f, 0.12f, 0.16f, 0, 0.9f, 0, true);

            hitbox = world.spawn(location, Interaction.class, i -> {
                i.setInteractionWidth(1.2f);
                i.setInteractionHeight(1.3f);
                i.setResponsive(true);
                i.setPersistent(false);
            });
            label = world.spawn(location.clone().add(0, 1.6, 0), TextDisplay.class, t -> {
                t.setBillboard(Display.Billboard.CENTER);
                t.setPersistent(false);
            });
        }

        private void addPart(Material material, float width, float height, float depth, float x, float y, float z, boolean lid) {
            BlockDisplay display = location.getWorld().spawn(location, BlockDisplay.class, d -> {
                d.setBlock(material.createBlockData());
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.YELLOW);
                d.setPersistent(false);
            });
            parts.add(new Part(display, width, height, depth, x, y, z, lid));
        }

        void open(Player player) {
            if (state != State.WAITING) return;
            state = State.OPENING;
            frame = 0;
            opener = player.getUniqueId();
            label.setText("");
        }

        @Override
        public void run() {
            // Bei Pause bleibt alles stehen, genau wie der Rest der Challenge
            if (!Main.getInstance().isRunning()) return;
            frame++;
            switch (state) {
                case FALLING -> fall();
                case WAITING -> waitForPlayer();
                case OPENING -> animateOpening();
            }
        }

        private void fall() {
            World world = location.getWorld();
            if (frame % FALL_STEP == 1) {
                int target = frame - 1 + FALL_STEP;
                float left = 1f - (float) target / FALL_FRAMES;
                yaw += 0.45f;
                render(FALL_STEP, dropHeight * left, 1f, (target / FALL_STEP % 2 == 0 ? 0.2f : -0.2f) * left, 0f, 0f);
                world.spawnParticle(Particle.SNOWFLAKE, location.clone().add(0, dropHeight * left + 2, 0), 8, 0.3, 0.8, 0.3, 0.01);
            }

            if (frame >= FALL_FRAMES) {
                world.playSound(location, Sound.BLOCK_WOOL_PLACE, 1.5f, 0.8f);
                world.playSound(location, Sound.BLOCK_NOTE_BLOCK_CHIME, 1.5f, 1.2f);
                world.spawnParticle(Particle.POOF, location, 15, 0.5, 0.1, 0.5, 0.05);
                state = State.WAITING;
                frame = 0;
            }
        }

        private void waitForPlayer() {
            // Kleiner Huepfer alle zwei Sekunden, damit man das Geschenk bemerkt
            int hop = frame % 20;
            if (hop == 1) render(2, 0.35f, 1f, 0f, 0f, 0f);
            if (hop == 3) render(2, 0f, 1f, 0f, 0f, 0f);

            if (frame % (20 / FRAME_TICKS) != 1) return;
            Player player = Bukkit.getPlayer(owner);
            if (player != null && canPlay(player)) {
                followOwner(player);
                label.setText(Main.getInstance().getMessage("messages.presents.waiting").replace("%player%", player.getName()));
            }
            location.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, location.clone().add(0, 0.6, 0), 4, 0.6, 0.4, 0.6, 0);
        }

        // Kneifen gilt nicht: Wer weglaeuft oder die Dimension wechselt, hat das Geschenk gleich wieder neben sich
        private void followOwner(Player player) {
            boolean nearby = hitbox.isValid() && player.getWorld().equals(location.getWorld())
                    && player.getLocation().distanceSquared(location) <= FOLLOW_DISTANCE * FOLLOW_DISTANCE;
            if (nearby) return;

            // Neu bauen statt teleportieren, weil die alten Entities mit ihrem Chunk schon entladen sein koennen
            removeEntities();
            build(findLandingSpot(player));
            render(0, 0f, 1f, 0f, 0f, 0f);
            location.getWorld().spawnParticle(Particle.POOF, location, 15, 0.5, 0.3, 0.5, 0.05);
            location.getWorld().playSound(location, Sound.ENTITY_ITEM_PICKUP, 0.7f, 0.7f);
        }

        private void animateOpening() {
            World world = location.getWorld();
            Location center = location.clone().add(0, 0.8, 0);

            if (frame <= SHAKE_FRAMES) {
                // Immer staerkeres Wackeln und Pulsieren mit steigenden Toenen
                float progress = (float) frame / SHAKE_FRAMES;
                if (frame % OPEN_STEP == 1) {
                    boolean left = frame / OPEN_STEP % 2 == 0;
                    render(OPEN_STEP, 0f, 1f + progress * 0.25f, (left ? 0.3f : -0.3f) * progress, 0f, 0f);
                }
                if (frame % (progress < 0.5f ? 4 : 2) == 0) {
                    world.playSound(location, Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 0.5f + progress * 1.5f);
                    world.spawnParticle(Particle.ENCHANT, center, 15, 0.4, 0.4, 0.4, 1);
                }
                return;
            }

            int lidFrame = frame - SHAKE_FRAMES;
            if (lidFrame == 1) {
                world.playSound(location, Sound.ENTITY_FIREWORK_ROCKET_LARGE_BLAST, 1.5f, 1f);
                world.playSound(location, Sound.BLOCK_CHEST_OPEN, 1.5f, 1.2f);
                world.spawnParticle(Particle.FIREWORK, center, 80, 0.2, 0.2, 0.2, 0.2);
                world.spawnParticle(Particle.TOTEM_OF_UNDYING, center, 60, 0.2, 0.3, 0.2, 0.4);
            }
            if (lidFrame <= LID_FRAMES) {
                if (lidFrame % OPEN_STEP == 1) {
                    float progress = (float) (lidFrame - 1 + OPEN_STEP) / LID_FRAMES;
                    render(OPEN_STEP, 0f, 1.25f, 0f, 3.5f * progress, progress * 4f);
                }
                world.spawnParticle(Particle.END_ROD, center, 6, 0.1, 0.1, 0.1, 0.12);
                return;
            }

            int shrinkFrame = lidFrame - LID_FRAMES;
            if (shrinkFrame == 1) {
                Player player = Bukkit.getPlayer(opener);
                if (player != null && canPlay(player)) loot.give(player, location);
                render(SHRINK_FRAMES, 0f, 0.01f, 0f, 3.5f, 4f);
            }
            if (shrinkFrame > SHRINK_FRAMES) remove();
        }

        // Schickt die Zielposition, die der Client innerhalb der angegebenen Frames erreicht
        private void render(int frames, float height, float scale, float tilt, float lidHeight, float lidSpin) {
            Quaternionf boxRotation = new Quaternionf().rotateZ(tilt).rotateY(yaw);
            for (Part part : parts) {
                // Block-Displays drehen sich um die Ecke, deshalb jedes Teil um die halbe Breite verschieben
                Vector3f corner = new Vector3f(part.x() - part.width() / 2, part.y(), part.z() - part.depth() / 2);
                Quaternionf rotation = new Quaternionf(boxRotation);
                if (part.lid()) {
                    Quaternionf spin = new Quaternionf().rotateX(lidSpin);
                    corner.sub(0, 0.8f, 0).rotate(spin).add(0, 0.8f + lidHeight, 0);
                    rotation.mul(spin);
                }
                corner.mul(scale).rotate(boxRotation).add(0, height, 0);
                Vector3f size = new Vector3f(part.width(), part.height(), part.depth()).mul(scale);

                part.display().setInterpolationDuration(frames * FRAME_TICKS);
                part.display().setInterpolationDelay(0);
                part.display().setTransformation(new Transformation(corner, rotation, size, new Quaternionf()));
            }
        }

        void remove() {
            cancel();
            presents.remove(this);
            removeEntities();
        }

        private void removeEntities() {
            for (Part part : parts) part.display().remove();
            parts.clear();
            for (Entity entity : List.of(hitbox, label)) entity.remove();
        }
    }
}
