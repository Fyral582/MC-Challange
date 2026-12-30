package de.Fyral.challange.challanges;

import de.Fyral.challange.Main;
import org.bukkit.Bukkit;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.BiConsumer;

// Alles, was aus einem Geschenk kommen kann. Enderdrachen fehlen absichtlich: Ihr Tod zaehlt als gewonnene Challenge
class PresentLoot {

    private enum Quality {
        JACKPOT("jackpot", Sound.UI_TOAST_CHALLENGE_COMPLETE),
        GOOD("good", Sound.ENTITY_PLAYER_LEVELUP),
        TRASH("trash", Sound.ENTITY_VILLAGER_NO),
        DANGER("danger", Sound.ENTITY_WITHER_SPAWN),
        CHAOS("chaos", Sound.ENTITY_EVOKER_PREPARE_SUMMON);

        private final String key;
        private final Sound sound;

        Quality(String key, Sound sound) {
            this.key = key;
            this.sound = sound;
        }
    }

    private record Outcome(String key, int weight, Quality quality, BiConsumer<Player, Location> action) {}

    private static final int TELEPORT_ATTEMPTS = 10;

    private final Random random = new Random();
    private final List<Outcome> outcomes = new ArrayList<>();
    private int totalWeight = 0;
    // Zaehlt bei jedem Reset hoch, damit ein noch ladender Teleport niemanden in die alte Welt schickt
    private int round = 0;

    PresentLoot() {
        add("netherite", 3, Quality.JACKPOT, (p, l) -> drop(l, pick(Material.NETHERITE_HELMET, Material.NETHERITE_CHESTPLATE,
                Material.NETHERITE_LEGGINGS, Material.NETHERITE_BOOTS, Material.NETHERITE_SWORD, Material.NETHERITE_PICKAXE)));
        add("diamonds", 6, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.DIAMOND, between(8, 16))));
        add("god_apple", 4, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.ENCHANTED_GOLDEN_APPLE), new ItemStack(Material.GOLDEN_APPLE, 3)));
        add("elytra", 3, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.ELYTRA), new ItemStack(Material.FIREWORK_ROCKET, 32)));
        add("totem", 4, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.TOTEM_OF_UNDYING)));
        add("super_sword", 4, Quality.JACKPOT, (p, l) -> drop(l, superSword()));
        add("dragon_kit", 4, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.ENDER_PEARL, 12), new ItemStack(Material.BLAZE_ROD, 6)));

        add("iron", 6, Quality.GOOD, (p, l) -> drop(l, new ItemStack(Material.IRON_INGOT, between(16, 32)), new ItemStack(Material.COOKED_BEEF, 16)));
        add("experience", 5, Quality.GOOD, (p, l) -> p.giveExpLevels(30));
        add("healing", 4, Quality.GOOD, (p, l) -> heal(p));
        add("wolves", 4, Quality.GOOD, (p, l) -> spawn(l, Wolf.class, 3, wolf -> wolf.setOwner(p)));
        add("super_powers", 4, Quality.GOOD, (p, l) -> effects(p, 60, 2, PotionEffectType.SPEED, PotionEffectType.HASTE, PotionEffectType.STRENGTH));

        add("nothing", 5, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.STICK)));
        add("coal", 5, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.COAL)));
        add("rotten_flesh", 5, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.ROTTEN_FLESH, 64)));
        add("potato", 4, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.POISONOUS_POTATO, 3)));
        add("socks", 4, Quality.TRASH, (p, l) -> drop(l, damaged(Material.LEATHER_BOOTS)));
        add("chickens", 4, Quality.TRASH, (p, l) -> spawn(l, Chicken.class, 15, chicken -> {}));

        add("wither", 2, Quality.DANGER, (p, l) -> spawn(l, Wither.class, 1, wither -> wither.setInvulnerableTicks(220)));
        add("warden", 2, Quality.DANGER, (p, l) -> spawn(l, Warden.class, 1, warden -> {}));
        add("creepers", 5, Quality.DANGER, (p, l) -> spawnCreepers(l));
        add("zombies", 6, Quality.DANGER, (p, l) -> spawn(l, Zombie.class, 7, zombie -> zombie.setTarget(p)));
        add("silverfish", 4, Quality.DANGER, (p, l) -> spawn(l, Silverfish.class, 12, fish -> fish.setTarget(p)));
        add("blazes", 4, Quality.DANGER, (p, l) -> spawn(l, Blaze.class, 3, blaze -> blaze.setTarget(p)));
        add("ravager", 3, Quality.DANGER, (p, l) -> spawn(l, Ravager.class, 1, ravager -> ravager.setTarget(p)));
        add("tnt", 5, Quality.DANGER, (p, l) -> spawnTnt(l));

        add("teleport", 7, Quality.CHAOS, (p, l) -> teleportRandomly(p));
        add("dimension", 3, Quality.CHAOS, (p, l) -> teleportToOtherDimension(p));
        add("swap", 5, Quality.CHAOS, (p, l) -> swapWithOtherPlayer(p));
        add("rocket", 5, Quality.CHAOS, (p, l) -> launch(p));
        add("lightning", 3, Quality.CHAOS, (p, l) -> p.getWorld().strikeLightning(p.getLocation()));
        add("anvils", 4, Quality.CHAOS, (p, l) -> rainAnvils(p));
        add("cobwebs", 4, Quality.CHAOS, (p, l) -> trapInCobwebs(p));
        add("shuffle", 4, Quality.CHAOS, (p, l) -> shuffleInventory(p));
        add("butterfingers", 3, Quality.CHAOS, (p, l) -> dropHotbar(p));
        add("dizzy", 4, Quality.CHAOS, (p, l) -> effects(p, 20, 1, PotionEffectType.BLINDNESS, PotionEffectType.NAUSEA, PotionEffectType.SLOWNESS));
    }

    private void add(String key, int weight, Quality quality, BiConsumer<Player, Location> action) {
        outcomes.add(new Outcome(key, weight, quality, action));
        totalWeight += weight;
    }

    void cancelPending() {
        round++;
    }

    void give(Player player, Location location) {
        int roll = random.nextInt(totalWeight);
        for (Outcome outcome : outcomes) {
            roll -= outcome.weight();
            if (roll >= 0) continue;
            announce(player, outcome);
            outcome.action().accept(player, location);
            return;
        }
    }

    private void announce(Player player, Outcome outcome) {
        Main plugin = Main.getInstance();
        String result = plugin.getMessage("messages.presents.loot." + outcome.key());
        player.sendTitle(plugin.getMessage("messages.presents.quality." + outcome.quality().key), result, 5, 50, 15);
        player.playSound(player.getLocation(), outcome.quality().sound, 1f, 1f);
        Bukkit.broadcastMessage(plugin.getMessage("messages.presents.result")
                .replace("%player%", player.getName())
                .replace("%loot%", result));
    }

    private int between(int min, int max) {
        return min + random.nextInt(max - min + 1);
    }

    private ItemStack pick(Material... materials) {
        return new ItemStack(materials[random.nextInt(materials.length)]);
    }

    // Laesst die Items wie eine Fontaene aus dem Geschenk springen
    private void drop(Location location, ItemStack... items) {
        for (ItemStack stack : items) {
            Item item = location.getWorld().dropItem(location.clone().add(0, 0.8, 0), stack);
            item.setVelocity(new Vector(random.nextDouble() * 0.2 - 0.1, 0.4, random.nextDouble() * 0.2 - 0.1));
            item.setPickupDelay(20);
            item.setGlowing(true);
        }
    }

    private ItemStack superSword() {
        ItemStack sword = new ItemStack(Material.DIAMOND_SWORD);
        sword.addEnchantment(Enchantment.SHARPNESS, 5);
        sword.addEnchantment(Enchantment.LOOTING, 3);
        sword.addEnchantment(Enchantment.FIRE_ASPECT, 2);
        sword.addEnchantment(Enchantment.UNBREAKING, 3);
        return sword;
    }

    private ItemStack damaged(Material material) {
        ItemStack item = new ItemStack(material);
        item.editMeta(org.bukkit.inventory.meta.Damageable.class, meta -> meta.setDamage(material.getMaxDurability() - 1));
        return item;
    }

    private void heal(Player player) {
        player.heal(40);
        player.setFoodLevel(20);
        player.setSaturation(20f);
        effects(player, 20, 1, PotionEffectType.REGENERATION);
    }

    private void effects(Player player, int seconds, int level, PotionEffectType... types) {
        for (PotionEffectType type : types) player.addPotionEffect(new PotionEffect(type, seconds * 20, level - 1));
    }

    private <T extends LivingEntity> void spawn(Location location, Class<T> type, int count, java.util.function.Consumer<T> setup) {
        for (int i = 0; i < count; i++) {
            Location spot = location.clone().add(random.nextInt(5) - 2, 0, random.nextInt(5) - 2);
            if (count == 1 || !spot.getBlock().isPassable() || !spot.getBlock().getRelative(0, 1, 0).isPassable()) spot = location;
            setup.accept(location.getWorld().spawn(spot, type));
        }
        location.getWorld().spawnParticle(Particle.POOF, location, 40, 1.5, 0.5, 1.5, 0.05);
    }

    private void spawnCreepers(Location location) {
        spawn(location, Creeper.class, 3, creeper -> {});
        spawn(location, Creeper.class, 1, creeper -> creeper.setPowered(true));
    }

    private void spawnTnt(Location location) {
        for (int i = 0; i < 4; i++) {
            location.getWorld().spawn(location.clone().add(0, 0.5, 0), TNTPrimed.class, tnt -> {
                tnt.setFuseTicks(70);
                tnt.setVelocity(new Vector(random.nextDouble() * 0.5 - 0.25, 0.4, random.nextDouble() * 0.5 - 0.25));
            });
        }
    }

    private void launch(Player player) {
        player.leaveVehicle();
        player.setVelocity(new Vector(0, 2.5, 0));
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 30 * 20, 0));
        player.getWorld().spawnParticle(Particle.FIREWORK, player.getLocation(), 60, 0.3, 0.1, 0.3, 0.1);
        player.getWorld().playSound(player.getLocation(), Sound.ENTITY_FIREWORK_ROCKET_LAUNCH, 2f, 0.7f);
    }

    private void rainAnvils(Player player) {
        for (int i = 0; i < 8; i++) {
            Location spot = player.getLocation().getBlock().getLocation().add(random.nextInt(5) - 1.5, between(8, 14), random.nextInt(5) - 1.5);
            if (!spot.getBlock().isPassable()) continue;
            player.getWorld().spawn(spot, FallingBlock.class, anvil -> {
                anvil.setBlockData(Material.ANVIL.createBlockData());
                anvil.setHurtEntities(true);
                anvil.setDamagePerBlock(1f);
                anvil.setMaxDamage(6);
                anvil.setDropItem(false);
            });
        }
    }

    private void trapInCobwebs(Player player) {
        Block center = player.getLocation().getBlock();
        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) {
                    Block block = center.getRelative(x, y, z);
                    if (block.getType().isAir()) block.setType(Material.COBWEB);
                }
            }
        }
    }

    private void shuffleInventory(Player player) {
        List<ItemStack> items = Arrays.asList(player.getInventory().getStorageContents());
        Collections.shuffle(items, random);
        player.getInventory().setStorageContents(items.toArray(new ItemStack[0]));
    }

    private void dropHotbar(Player player) {
        for (int slot = 0; slot < 9; slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().isAir()) continue;
            player.getInventory().setItem(slot, null);
            Item dropped = player.getWorld().dropItem(player.getEyeLocation(), item);
            dropped.setVelocity(new Vector(random.nextDouble() * 0.6 - 0.3, 0.3, random.nextDouble() * 0.6 - 0.3));
            dropped.setPickupDelay(40);
        }
    }

    private void swapWithOtherPlayer(Player player) {
        List<Player> others = new ArrayList<>(Bukkit.getOnlinePlayers());
        others.removeIf(other -> other.equals(player) || !Presents.canPlay(other));
        if (others.isEmpty()) {
            teleportRandomly(player);
            return;
        }
        Player other = others.get(random.nextInt(others.size()));
        Location playerLocation = player.getLocation();
        Location otherLocation = other.getLocation();
        teleport(player, otherLocation);
        teleport(other, playerLocation);
    }

    private void teleportRandomly(Player player) {
        World world = player.getWorld();
        // Weiter draussen ist im End nur Leere, deshalb dort auf der Hauptinsel bleiben
        if (world.getEnvironment() == World.Environment.THE_END) {
            teleportNear(player, new Location(world, 0, 64, 0), 0, 60, TELEPORT_ATTEMPTS, round);
        } else {
            teleportNear(player, player.getLocation(), 300, 1000, TELEPORT_ATTEMPTS, round);
        }
    }

    private void teleportToOtherDimension(Player player) {
        boolean toNether = player.getWorld().getEnvironment() == World.Environment.NORMAL;
        World target = Main.getInstance().getActiveDimension(toNether ? World.Environment.NETHER : World.Environment.NORMAL);
        if (target == null) {
            teleportRandomly(player);
            return;
        }
        Location from = player.getLocation();
        double factor = toNether ? 1 / 8.0 : player.getWorld().getEnvironment() == World.Environment.NETHER ? 8 : 1;
        teleportNear(player, new Location(target, from.getX() * factor, 64, from.getZ() * factor), 0, 100, TELEPORT_ATTEMPTS, round);
    }

    // Laedt die Ziel-Chunks asynchron, damit der Server beim Teleport nicht haengt
    private void teleportNear(Player player, Location center, int minDistance, int maxDistance, int attemptsLeft, int startRound) {
        if (attemptsLeft <= 0) {
            launch(player);
            return;
        }
        double angle = random.nextDouble() * 2 * Math.PI;
        int distance = between(minDistance, maxDistance);
        int x = center.getBlockX() + (int) (Math.cos(angle) * distance);
        int z = center.getBlockZ() + (int) (Math.sin(angle) * distance);
        World world = center.getWorld();

        world.getChunkAtAsync(x >> 4, z >> 4).thenAccept(chunk -> {
            if (startRound != round || !Main.getInstance().isRunning() || !Presents.canPlay(player)) return;
            Location spot = findSafeSpot(world, x, z);
            if (spot != null) {
                teleport(player, spot);
            } else {
                teleportNear(player, center, minDistance, maxDistance, attemptsLeft - 1, startRound);
            }
        });
    }

    private Location findSafeSpot(World world, int x, int z) {
        // Im Nether von unterhalb der Bedrock-Decke suchen, sonst direkt an der Oberflaeche
        boolean nether = world.getEnvironment() == World.Environment.NETHER;
        int top = nether ? 115 : world.getHighestBlockYAt(x, z, HeightMap.MOTION_BLOCKING) + 1;
        int bottom = nether ? 32 : top;
        for (int y = top; y >= bottom; y--) {
            Block feet = world.getBlockAt(x, y, z);
            Block ground = feet.getRelative(0, -1, 0);
            if (isFree(feet) && isFree(feet.getRelative(0, 1, 0)) && ground.isSolid()
                    && ground.getType() != Material.MAGMA_BLOCK && ground.getType() != Material.CACTUS) {
                return new Location(world, x + 0.5, y, z + 0.5);
            }
        }
        return null;
    }

    private boolean isFree(Block block) {
        return block.isPassable() && !block.isLiquid() && block.getType() != Material.FIRE && block.getType() != Material.SOUL_FIRE;
    }

    private void teleport(Player player, Location target) {
        player.leaveVehicle();
        player.getWorld().spawnParticle(Particle.PORTAL, player.getLocation().add(0, 1, 0), 80, 0.4, 0.8, 0.4, 0.5);
        player.setFallDistance(0f);
        player.teleport(target);
        target.getWorld().playSound(target, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
    }
}
