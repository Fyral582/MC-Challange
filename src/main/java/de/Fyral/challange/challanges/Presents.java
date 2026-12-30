package de.Fyral.challange.challanges;

import de.Fyral.challange.Main;
import org.bukkit.Bukkit;
import org.bukkit.Color;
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
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

public class Presents implements Listener {

    private static final int FRAME_TICKS = 2;
    private static final int FALL_FRAMES = 35;
    private static final int OPEN_SECONDS = 60;
    private static final int SHAKE_FRAMES = 30;
    private static final int LID_FRAMES = 10;
    private static final int SHRINK_FRAMES = 6;
    private static final float DROP_HEIGHT = 12f;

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
    private final PresentLoot loot = new PresentLoot();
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
        loot.cancelPending();
        clear();
        setRandomTime();
        saveState();
    }

    public void clear() {
        for (Present present : new ArrayList<>(presents)) present.remove();
    }

    static boolean canPlay(Player player) {
        return player.isOnline() && !player.isDead()
                && (player.getGameMode() == GameMode.SURVIVAL || player.getGameMode() == GameMode.ADVENTURE);
    }

    private void spawnPresent(Player owner) {
        presents.add(new Present(owner, findLandingSpot(owner)));
        owner.sendMessage(Main.getInstance().getMessage("messages.presents.incoming"));
        owner.playSound(owner.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1.6f);
    }

    // Sucht auf Hoehe des Spielers statt an der Oberflaeche, damit es auch in Hoehlen und im Nether klappt
    private Location findLandingSpot(Player player) {
        Location base = player.getLocation();
        for (int attempt = 0; attempt < 20; attempt++) {
            int dx = random.nextInt(9) - 4;
            int dz = random.nextInt(9) - 4;
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue;

            for (int dy = 2; dy >= -4; dy--) {
                Block feet = base.getWorld().getBlockAt(base.getBlockX() + dx, base.getBlockY() + dy, base.getBlockZ() + dz);
                if (feet.isPassable() && !feet.isLiquid() && feet.getRelative(0, 1, 0).isPassable()
                        && feet.getRelative(0, -1, 0).isSolid()) {
                    return feet.getLocation().add(0.5, 0, 0.5);
                }
            }
        }
        return base.getBlock().getLocation().add(0.5, 0, 0.5);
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
        private final Location location;
        private final List<Part> parts = new ArrayList<>();
        private final Interaction hitbox;
        private final TextDisplay label;

        private State state = State.FALLING;
        private int frame = 0;
        private float yaw = 0;
        private UUID opener;

        Present(Player owner, Location location) {
            this.owner = owner.getUniqueId();
            this.location = location;
            World world = location.getWorld();
            Material[] colors = COLORS[random.nextInt(COLORS.length)];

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

            render(DROP_HEIGHT, 1f, 0f, 0f, 0f);
            runTaskTimer(Main.getInstance(), 1L, FRAME_TICKS);
        }

        private void addPart(Material material, float width, float height, float depth, float x, float y, float z, boolean lid) {
            BlockDisplay display = location.getWorld().spawn(location, BlockDisplay.class, d -> {
                d.setBlock(material.createBlockData());
                d.setBrightness(new Display.Brightness(15, 15));
                d.setGlowing(true);
                d.setGlowColorOverride(Color.YELLOW);
                d.setInterpolationDuration(FRAME_TICKS);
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
            float left = 1f - (float) frame / FALL_FRAMES;
            yaw += 0.25f;
            render(DROP_HEIGHT * left, 1f, (float) Math.sin(frame * 0.35f) * 0.25f * left, 0f, 0f);
            World world = location.getWorld();
            world.spawnParticle(Particle.SNOWFLAKE, location.clone().add(0, DROP_HEIGHT * left + 1, 0), 3, 0.3, 0.3, 0.3, 0.01);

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
            float height = hop < 6 ? (float) Math.sin(Math.PI * hop / 6) * 0.35f : 0f;
            yaw += 0.03f;
            render(height, 1f, 0f, 0f, 0f);

            int framesPerSecond = 20 / FRAME_TICKS;
            int secondsLeft = OPEN_SECONDS - frame / framesPerSecond;
            if (frame % framesPerSecond == 1) {
                Player player = Bukkit.getPlayer(owner);
                label.setText(Main.getInstance().getMessage("messages.presents.label")
                        .replace("%player%", player != null ? player.getName() : "?")
                        .replace("%time%", String.valueOf(secondsLeft)));
                location.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, location.clone().add(0, 0.6, 0), 4, 0.6, 0.4, 0.6, 0);
            }

            if (secondsLeft <= 0) openByItself();
        }

        // Kneifen gilt nicht: Wer sein Geschenk ignoriert, bekommt es trotzdem ab
        private void openByItself() {
            Player player = Bukkit.getPlayer(owner);
            if (player == null || !canPlay(player)) {
                remove();
                return;
            }
            player.sendMessage(Main.getInstance().getMessage("messages.presents.opens_itself"));
            boolean nearby = hitbox.isValid() && player.getWorld().equals(location.getWorld())
                    && player.getLocation().distanceSquared(location) < 32 * 32;
            if (nearby) {
                open(player);
            } else {
                remove();
                loot.give(player, player.getLocation());
            }
        }

        private void animateOpening() {
            World world = location.getWorld();
            Location center = location.clone().add(0, 0.8, 0);

            if (frame <= SHAKE_FRAMES) {
                // Immer staerkeres Wackeln und Pulsieren mit steigenden Toenen
                float progress = (float) frame / SHAKE_FRAMES;
                float tilt = (float) Math.sin(frame * 1.9f) * 0.3f * progress;
                float scale = 1f + progress * 0.25f + (float) Math.sin(frame * 1.2f) * 0.08f * progress;
                render(0f, scale, tilt, 0f, 0f);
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
                float progress = (float) lidFrame / LID_FRAMES;
                render(0f, 1.25f, 0f, 3.5f * progress, progress * 7f);
                world.spawnParticle(Particle.END_ROD, center, 6, 0.1, 0.1, 0.1, 0.12);
                return;
            }

            int shrinkFrame = lidFrame - LID_FRAMES;
            if (shrinkFrame == 1) {
                Player player = Bukkit.getPlayer(opener);
                if (player != null && canPlay(player)) loot.give(player, location);
            }
            if (shrinkFrame <= SHRINK_FRAMES) {
                render(0f, Math.max(0.01f, 1.25f * (1f - (float) shrinkFrame / SHRINK_FRAMES)), 0f, 3.5f, 7f);
                return;
            }
            remove();
        }

        private void render(float height, float scale, float tilt, float lidHeight, float lidSpin) {
            for (Part part : parts) {
                Matrix4f matrix = new Matrix4f()
                        .translate(0, height, 0)
                        .rotateZ(tilt)
                        .rotateY(yaw)
                        .scale(scale);
                if (part.lid()) {
                    matrix.translate(0, lidHeight, 0)
                            .translate(0, 0.8f, 0).rotateX(lidSpin).translate(0, -0.8f, 0);
                }
                // Block-Displays drehen sich um die Ecke, deshalb jedes Teil um die halbe Breite verschieben
                matrix.translate(part.x() - part.width() / 2, part.y(), part.z() - part.depth() / 2)
                        .scale(part.width(), part.height(), part.depth());
                part.display().setInterpolationDelay(0);
                part.display().setTransformationMatrix(matrix);
            }
        }

        void remove() {
            cancel();
            presents.remove(this);
            for (Part part : parts) part.display().remove();
            for (Entity entity : List.of(hitbox, label)) entity.remove();
        }
    }
}
