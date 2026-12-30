package de.Fyral.challange.challanges;

import de.Fyral.challange.Main;
import org.bukkit.Bukkit;
import org.bukkit.DyeColor;
import org.bukkit.HeightMap;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.block.Block;
import org.bukkit.block.ShulkerBox;
import org.bukkit.block.TileState;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Bat;
import org.bukkit.entity.Bee;
import org.bukkit.entity.Blaze;
import org.bukkit.entity.Breeze;
import org.bukkit.entity.CaveSpider;
import org.bukkit.entity.Chicken;
import org.bukkit.entity.Creeper;
import org.bukkit.entity.Enderman;
import org.bukkit.entity.Evoker;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Horse;
import org.bukkit.entity.IronGolem;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Phantom;
import org.bukkit.entity.PiglinBrute;
import org.bukkit.entity.Player;
import org.bukkit.entity.Rabbit;
import org.bukkit.entity.Ravager;
import org.bukkit.entity.Sheep;
import org.bukkit.entity.Silverfish;
import org.bukkit.entity.Skeleton;
import org.bukkit.entity.Slime;
import org.bukkit.entity.Snowman;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Vindicator;
import org.bukkit.entity.WanderingTrader;
import org.bukkit.entity.Warden;
import org.bukkit.entity.Witch;
import org.bukkit.entity.Wither;
import org.bukkit.entity.Wolf;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;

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

    private record Outcome(String key, int weight, Quality quality, Predicate<Player> possible,
                           BiConsumer<Player, Location> action) {}

    private static final int TELEPORT_ATTEMPTS = 10;

    private final Random random = new Random();
    private final List<Outcome> outcomes = new ArrayList<>();
    private int totalWeight = 0;
    // Zaehlt bei jedem Reset hoch, damit ein noch ladender Teleport niemanden in die alte Welt schickt
    private int round = 0;
    private final Map<UUID, Resize> resizes = new HashMap<>();
    private final List<Material> randomItems = Arrays.stream(Material.values()).filter(PresentLoot::isSurvivalItem).toList();

    PresentLoot(Consumer<Player> dropPresent) {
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
        add("healing", 4, Quality.GOOD, (p, l) -> affected(p, Main.getInstance().getSharedHealth().isActive()).forEach(this::heal));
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
        add("swap", 5, Quality.CHAOS, this::hasTeammates, (p, l) -> swapWithOtherPlayer(p));
        add("rocket", 5, Quality.CHAOS, (p, l) -> launch(p));
        add("lightning", 3, Quality.CHAOS, (p, l) -> p.getWorld().strikeLightning(p.getLocation()));
        add("anvils", 4, Quality.CHAOS, (p, l) -> rainAnvils(p));
        add("cobwebs", 4, Quality.CHAOS, (p, l) -> trapInCobwebs(p));
        add("shuffle", 4, Quality.CHAOS, (p, l) -> shuffleInventory(p));
        add("butterfingers", 3, Quality.CHAOS, (p, l) -> dropHotbar(p));
        add("dizzy", 4, Quality.CHAOS, (p, l) -> effects(p, 20, 1, PotionEffectType.BLINDNESS, PotionEffectType.NAUSEA, PotionEffectType.SLOWNESS));

        addMoreItems();
        addMoreMobs();
        addMoreChaos(dropPresent);
    }

    private void addMoreItems() {
        add("god_pickaxe", 3, Quality.JACKPOT, (p, l) -> drop(l, godPickaxe()));
        add("mace", 2, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.MACE), new ItemStack(Material.WIND_CHARGE, 16)));
        add("trident", 2, Quality.JACKPOT, (p, l) -> drop(l, trident()));
        add("shulker", 3, Quality.JACKPOT, (p, l) -> drop(l, filledShulker()));
        add("ender_eyes", 3, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.ENDER_EYE, 12)));
        add("diamond_armor", 3, Quality.JACKPOT, (p, l) -> drop(l, new ItemStack(Material.DIAMOND_HELMET), new ItemStack(Material.DIAMOND_CHESTPLATE),
                new ItemStack(Material.DIAMOND_LEGGINGS), new ItemStack(Material.DIAMOND_BOOTS)));

        add("books", 3, Quality.GOOD, (p, l) -> drop(l, randomBook(), randomBook(), randomBook()));
        add("nether_kit", 3, Quality.GOOD, (p, l) -> drop(l, new ItemStack(Material.OBSIDIAN, 10), new ItemStack(Material.FLINT_AND_STEEL)));
        add("potions", 3, Quality.GOOD, (p, l) -> drop(l, potion(PotionType.STRONG_HEALING), potion(PotionType.STRONG_HEALING),
                potion(PotionType.LONG_FIRE_RESISTANCE), potion(PotionType.STRONG_STRENGTH), potion(PotionType.LONG_SLOW_FALLING)));
        add("feast", 3, Quality.GOOD, (p, l) -> drop(l, new ItemStack(Material.CAKE), new ItemStack(Material.COOKIE, 32),
                new ItemStack(Material.PUMPKIN_PIE, 16), new ItemStack(Material.GOLDEN_CARROT, 16)));
        add("repair", 3, Quality.GOOD, (p, l) -> repairAll(p));
        add("christmas_tree", 3, Quality.GOOD, (p, l) -> growChristmasTree(l));
        add("team_gift", 3, Quality.GOOD, (p, l) -> {
            for (Player player : players()) drop(player.getLocation(), new ItemStack(Material.GOLDEN_APPLE, 3));
        });
        add("cat_eyes", 3, Quality.GOOD, (p, l) -> effects(p, 300, 1, PotionEffectType.NIGHT_VISION, PotionEffectType.FIRE_RESISTANCE));

        add("dirt", 3, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.DIRT, 64)));
        add("cookie", 3, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.COOKIE)));
        add("snowballs", 3, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.SNOWBALL, 16)));
        add("pufferfish", 3, Quality.TRASH, (p, l) -> drop(l, new ItemStack(Material.PUFFERFISH)));
        add("old_tools", 3, Quality.TRASH, (p, l) -> drop(l, damaged(Material.WOODEN_PICKAXE), damaged(Material.WOODEN_SWORD), damaged(Material.FISHING_ROD)));
    }

    private void addMoreMobs() {
        add("horse", 3, Quality.GOOD, (p, l) -> spawn(l, Horse.class, 1, horse -> {
            horse.setAdult();
            horse.setOwner(p);
            horse.getInventory().setSaddle(new ItemStack(Material.SADDLE));
            horse.getInventory().setArmor(new ItemStack(Material.DIAMOND_HORSE_ARMOR));
        }));
        add("golems", 3, Quality.GOOD, (p, l) -> spawn(l, IronGolem.class, 2, golem -> golem.setPlayerCreated(true)));
        add("trader", 3, Quality.GOOD, (p, l) -> {
            spawn(l, WanderingTrader.class, 1, trader -> {});
            drop(l, new ItemStack(Material.EMERALD, 24));
        });

        add("bats", 3, Quality.TRASH, (p, l) -> spawn(l, Bat.class, 15, bat -> bat.setAwake(true)));
        add("sheep", 3, Quality.TRASH, (p, l) -> spawn(l, Sheep.class, 8, sheep -> sheep.setColor(DyeColor.values()[random.nextInt(16)])));
        add("snowmen", 3, Quality.TRASH, (p, l) -> spawn(l, Snowman.class, 4, snowman -> {}));

        add("illagers", 2, Quality.DANGER, (p, l) -> {
            spawn(l, Evoker.class, 1, evoker -> evoker.setTarget(p));
            spawn(l, Vindicator.class, 2, vindicator -> vindicator.setTarget(p));
        });
        add("witches", 3, Quality.DANGER, (p, l) -> spawn(l, Witch.class, 3, witch -> witch.setTarget(p)));
        add("skeletons", 3, Quality.DANGER, (p, l) -> spawn(l, Skeleton.class, 5, skeleton -> {
            skeleton.setShouldBurnInDay(false);
            skeleton.setTarget(p);
        }));
        add("phantoms", 2, Quality.DANGER, (p, l) -> spawn(l, Phantom.class, 4, phantom -> {
            phantom.setShouldBurnInDay(false);
            phantom.setTarget(p);
        }));
        add("baby_zombies", 3, Quality.DANGER, (p, l) -> spawn(l, Zombie.class, 6, zombie -> {
            zombie.setBaby();
            zombie.setShouldBurnInDay(false);
            zombie.setTarget(p);
        }));
        add("killer_bunnies", 3, Quality.DANGER, (p, l) -> spawn(l, Rabbit.class, 3, rabbit -> {
            rabbit.setRabbitType(Rabbit.Type.THE_KILLER_BUNNY);
            rabbit.setTarget(p);
        }));
        add("bees", 3, Quality.DANGER, (p, l) -> spawn(l, Bee.class, 8, bee -> {
            bee.setAnger(1200);
            bee.setTarget(p);
        }));
        add("endermen", 2, Quality.DANGER, (p, l) -> spawn(l, Enderman.class, 3, enderman -> enderman.setTarget(p)));
        add("cave_spiders", 3, Quality.DANGER, (p, l) -> spawn(l, CaveSpider.class, 6, spider -> spider.setTarget(p)));
        add("brutes", 2, Quality.DANGER, (p, l) -> spawn(l, PiglinBrute.class, 2, brute -> {
            brute.setImmuneToZombification(true);
            brute.setTarget(p);
        }));
        add("breeze", 2, Quality.DANGER, (p, l) -> spawn(l, Breeze.class, 1, breeze -> breeze.setTarget(p)));
        add("giant_slime", 2, Quality.DANGER, (p, l) -> spawn(l, Slime.class, 1, slime -> {
            slime.setSize(6);
            slime.setTarget(p);
        }));
        add("chicken_jockeys", 2, Quality.DANGER, (p, l) -> spawn(l, Chicken.class, 3, chicken ->
                chicken.addPassenger(chicken.getWorld().spawn(chicken.getLocation(), Zombie.class, zombie -> {
                    zombie.setBaby();
                    zombie.setShouldBurnInDay(false);
                    zombie.setTarget(p);
                }))));
    }

    private void addMoreChaos(Consumer<Player> dropPresent) {
        add("one_heart", 2, Quality.DANGER, (p, l) ->
                affected(p, Main.getInstance().getSharedHealth().isActive()).forEach(player -> player.setHealth(Math.min(player.getHealth(), 2))));

        add("tiny", 3, Quality.CHAOS, (p, l) -> new Resize(p, -0.6));
        add("giant", 3, Quality.CHAOS, this::hasSpaceForGiant, (p, l) -> new Resize(p, 1.5));
        add("balloon", 3, Quality.CHAOS, (p, l) -> {
            effects(p, 8, 2, PotionEffectType.LEVITATION);
            effects(p, 30, 1, PotionEffectType.SLOW_FALLING);
        });
        add("item_rain", 4, Quality.CHAOS, (p, l) -> repeat(p, 25, 5, () -> dropRandomItem(p)));
        add("disco", 3, Quality.CHAOS, (p, l) -> repeat(p, 40, 5, () -> disco(p)));
        add("time_flip", 2, Quality.CHAOS, p -> p.getWorld().getEnvironment() == World.Environment.NORMAL,
                (p, l) -> p.getWorld().setFullTime(p.getWorld().getFullTime() + 12000));
        add("thunderstorm", 3, Quality.CHAOS, p -> p.getWorld().getEnvironment() == World.Environment.NORMAL, (p, l) -> startThunderstorm(p));
        add("gather", 3, Quality.CHAOS, this::hasTeammates, (p, l) -> {
            for (Player other : players()) if (!other.equals(p)) teleport(other, p.getLocation());
        });
        add("hungry", 3, Quality.CHAOS, (p, l) -> affected(p, Main.getInstance().getSharedHunger().isActive()).forEach(player -> {
            player.setFoodLevel(Math.min(player.getFoodLevel(), 4));
            player.setSaturation(0f);
        }));
        add("random_item", 3, Quality.CHAOS, (p, l) -> p.getInventory().setItemInMainHand(new ItemStack(randomItem())));
        add("ice_block", 3, Quality.CHAOS, (p, l) -> encaseInIce(p));
        add("hole", 3, Quality.CHAOS, (p, l) -> digHole(p));
        add("magma", 3, Quality.CHAOS, (p, l) -> turnFloorToMagma(p));
        add("flood", 2, Quality.CHAOS, (p, l) -> flood(p));
        add("more_presents", 4, Quality.CHAOS, (p, l) -> {
            dropPresent.accept(p);
            dropPresent.accept(p);
        });
        add("lose_levels", 3, Quality.CHAOS, (p, l) -> p.setLevel(p.getLevel() / 2));
    }

    private void add(String key, int weight, Quality quality, BiConsumer<Player, Location> action) {
        add(key, weight, quality, player -> true, action);
    }

    private void add(String key, int weight, Quality quality, Predicate<Player> possible, BiConsumer<Player, Location> action) {
        outcomes.add(new Outcome(key, weight, quality, possible, action));
        totalWeight += weight;
    }

    void cancelPending() {
        round++;
        for (Resize resize : new ArrayList<>(resizes.values())) resize.end();
    }

    void give(Player player, Location location) {
        // Passt ein Ergebnis gerade nicht, etwa Platztausch ohne Mitspieler, wird neu gewuerfelt
        Outcome outcome = roll();
        while (!outcome.possible().test(player)) outcome = roll();
        announce(player, outcome);
        outcome.action().accept(player, location);
    }

    private Outcome roll() {
        int roll = random.nextInt(totalWeight);
        for (Outcome outcome : outcomes) {
            roll -= outcome.weight();
            if (roll < 0) return outcome;
        }
        throw new IllegalStateException("Gewichte passen nicht zusammen");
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
        item.editMeta(Damageable.class, meta -> meta.setDamage(material.getMaxDurability() - 1));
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

    private <T extends LivingEntity> void spawn(Location location, Class<T> type, int count, Consumer<T> setup) {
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
        List<Player> others = players();
        others.remove(player);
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
                // Niemand bleibt allein zurueck, die Mitspieler kommen immer mit
                for (Player traveler : players()) teleport(traveler, spot);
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
        player.setGliding(false);
        player.teleport(target);
        target.getWorld().playSound(target, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
    }

    private List<Player> players() {
        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.removeIf(player -> !Presents.canPlay(player));
        return players;
    }

    // Bei geteilten Werten muessen alle dasselbe bekommen, sonst ueberschreibt der naechste Sync das Ergebnis
    private List<Player> affected(Player player, boolean shared) {
        return shared ? players() : List.of(player);
    }

    private boolean hasTeammates(Player player) {
        return players().size() > 1;
    }

    // Wiederholt etwas, bis es fertig ist oder die Runde endet. Bei Pause wartet es
    private void repeat(Player player, int times, int interval, Runnable action) {
        int startRound = round;
        new BukkitRunnable() {
            private int left = times;

            @Override
            public void run() {
                if (startRound != round || !Presents.canPlay(player)) {
                    cancel();
                    return;
                }
                if (!Main.getInstance().isRunning()) return;
                action.run();
                if (--left <= 0) cancel();
            }
        }.runTaskTimer(Main.getInstance(), 0L, interval);
    }

    private ItemStack godPickaxe() {
        ItemStack pickaxe = new ItemStack(Material.DIAMOND_PICKAXE);
        pickaxe.addEnchantment(Enchantment.EFFICIENCY, 5);
        pickaxe.addEnchantment(Enchantment.FORTUNE, 3);
        pickaxe.addEnchantment(Enchantment.UNBREAKING, 3);
        pickaxe.addEnchantment(Enchantment.MENDING, 1);
        return pickaxe;
    }

    private ItemStack trident() {
        ItemStack trident = new ItemStack(Material.TRIDENT);
        trident.addEnchantment(Enchantment.LOYALTY, 3);
        trident.addEnchantment(Enchantment.CHANNELING, 1);
        trident.addEnchantment(Enchantment.IMPALING, 5);
        return trident;
    }

    private ItemStack filledShulker() {
        ItemStack item = new ItemStack(Material.RED_SHULKER_BOX);
        item.editMeta(BlockStateMeta.class, meta -> {
            ShulkerBox box = (ShulkerBox) meta.getBlockState();
            List<ItemStack> content = new ArrayList<>(List.of(
                    new ItemStack(Material.DIAMOND, between(3, 8)), new ItemStack(Material.IRON_INGOT, between(10, 30)),
                    new ItemStack(Material.GOLD_INGOT, between(10, 30)), new ItemStack(Material.ENDER_PEARL, between(2, 6)),
                    new ItemStack(Material.GOLDEN_APPLE, 2), new ItemStack(Material.EXPERIENCE_BOTTLE, 16),
                    new ItemStack(Material.OAK_LOG, 64), new ItemStack(Material.COOKED_BEEF, 32), randomBook()));
            while (content.size() < 27) content.add(null);
            Collections.shuffle(content, random);
            box.getInventory().setContents(content.toArray(new ItemStack[0]));
            meta.setBlockState(box);
        });
        return item;
    }

    private ItemStack randomBook() {
        List<Enchantment> choices = List.of(Enchantment.PROTECTION, Enchantment.SHARPNESS, Enchantment.EFFICIENCY, Enchantment.UNBREAKING,
                Enchantment.MENDING, Enchantment.FORTUNE, Enchantment.LOOTING, Enchantment.POWER, Enchantment.INFINITY, Enchantment.FEATHER_FALLING);
        Enchantment enchantment = choices.get(random.nextInt(choices.size()));
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        book.editMeta(EnchantmentStorageMeta.class, meta -> meta.addStoredEnchant(enchantment, enchantment.getMaxLevel(), false));
        return book;
    }

    private ItemStack potion(PotionType type) {
        ItemStack potion = new ItemStack(Material.POTION);
        potion.editMeta(PotionMeta.class, meta -> meta.setBasePotionType(type));
        return potion;
    }

    private void repairAll(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            ItemStack item = player.getInventory().getItem(slot);
            if (item == null || item.getType().getMaxDurability() <= 0) continue;
            item.editMeta(Damageable.class, meta -> meta.setDamage(0));
            player.getInventory().setItem(slot, item);
        }
    }

    // Technische Bloecke und Spawn-Eier bleiben draussen, sonst koennte man damit einen Enderdrachen spawnen
    private static boolean isSurvivalItem(Material material) {
        if (material.isLegacy() || !material.isItem() || material.isAir()) return false;
        String name = material.name();
        if (name.endsWith("_SPAWN_EGG") || name.contains("COMMAND_BLOCK") || name.startsWith("STRUCTURE_") || name.startsWith("TEST_")) return false;
        return switch (material) {
            case BARRIER, BEDROCK, LIGHT, JIGSAW, DEBUG_STICK, KNOWLEDGE_BOOK, END_PORTAL_FRAME -> false;
            default -> true;
        };
    }

    private Material randomItem() {
        return randomItems.get(random.nextInt(randomItems.size()));
    }

    private void dropRandomItem(Player player) {
        Location spot = player.getEyeLocation().add(random.nextDouble() * 6 - 3, 0, random.nextDouble() * 6 - 3);
        if (!spot.getBlock().isPassable()) spot = player.getEyeLocation();
        for (int i = 0; i < 6 && spot.getBlock().getRelative(0, 1, 0).isPassable(); i++) spot.add(0, 1, 0);
        player.getWorld().dropItem(spot, new ItemStack(randomItem()));
        player.getWorld().playSound(spot, Sound.ENTITY_ITEM_PICKUP, 0.6f, 1.4f);
    }

    private void disco(Player player) {
        Location center = player.getLocation().add(0, 1, 0);
        player.getWorld().spawnParticle(Particle.NOTE, center, 8, 2, 1, 2, 1);
        player.getWorld().playSound(center, Sound.BLOCK_NOTE_BLOCK_BASEDRUM, 1f, 1f);
        player.getWorld().playSound(center, Sound.BLOCK_NOTE_BLOCK_BIT, 1f, (float) Math.pow(2, (random.nextInt(25) - 12) / 12.0));
    }

    private void startThunderstorm(Player player) {
        World world = player.getWorld();
        world.setStorm(true);
        world.setThundering(true);
        world.setWeatherDuration(180 * 20);
        world.setThunderDuration(180 * 20);
        repeat(player, 8, 30, () -> {
            double angle = random.nextDouble() * 2 * Math.PI;
            int distance = between(5, 12);
            Location spot = player.getLocation().add(Math.cos(angle) * distance, 0, Math.sin(angle) * distance);
            spot.setY(spot.getWorld().getHighestBlockYAt(spot) + 1);
            spot.getWorld().strikeLightning(spot);
        });
    }

    // Setzt nur in Luft und nie in jemanden hinein, sonst erstickt er
    private void placeSolid(Block block, Material material) {
        if (!block.getType().isAir()) return;
        if (!block.getWorld().getNearbyEntities(BoundingBox.of(block), entity -> entity instanceof LivingEntity).isEmpty()) return;
        block.setType(material);
    }

    private void growChristmasTree(Location location) {
        Block base = location.getBlock();
        Leaves leaves = (Leaves) Material.SPRUCE_LEAVES.createBlockData();
        leaves.setPersistent(true);

        for (int y = 0; y < 6; y++) placeSolid(base.getRelative(0, y, 0), Material.SPRUCE_LOG);
        int[] radius = {0, 0, 2, 1, 2, 1, 1};
        for (int y = 2; y < radius.length; y++) {
            for (int x = -radius[y]; x <= radius[y]; x++) {
                for (int z = -radius[y]; z <= radius[y]; z++) {
                    if (radius[y] == 2 && Math.abs(x) == 2 && Math.abs(z) == 2) continue;
                    Block block = base.getRelative(x, y, z);
                    if (!block.getType().isAir()) continue;
                    if (random.nextInt(8) == 0) placeSolid(block, random.nextBoolean() ? Material.GLOWSTONE : Material.REDSTONE_BLOCK);
                    else block.setBlockData(leaves);
                }
            }
        }
        placeSolid(base.getRelative(0, radius.length, 0), Material.GOLD_BLOCK);
        location.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, location.clone().add(0, 3, 0), 60, 1.5, 2, 1.5, 0);
    }

    private void encaseInIce(Player player) {
        Block feet = player.getLocation().getBlock();
        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 2; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (x == 0 && z == 0 && y < 2) continue;
                    placeSolid(feet.getRelative(x, y, z), Material.PACKED_ICE);
                }
            }
        }
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_GLASS_BREAK, 1f, 0.6f);
    }

    private void digHole(Player player) {
        Block feet = player.getLocation().getBlock();
        player.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 10 * 20, 0));
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (int depth = 1; depth <= 12; depth++) {
                    Block block = feet.getRelative(x, -depth, z);
                    // Immer einen festen Boden uebrig lassen und nie Lava anzapfen
                    if (!isReplaceable(block) || !block.getRelative(0, -1, 0).isSolid() || touchesLava(block)) break;
                    block.setType(Material.AIR);
                }
            }
        }
        player.getWorld().playSound(player.getLocation(), Sound.BLOCK_PISTON_EXTEND, 1f, 0.5f);
    }

    private boolean isReplaceable(Block block) {
        return block.isSolid() && block.getType().getHardness() >= 0 && !(block.getState() instanceof TileState);
    }

    private boolean touchesLava(Block block) {
        return block.getRelative(1, 0, 0).getType() == Material.LAVA || block.getRelative(-1, 0, 0).getType() == Material.LAVA
                || block.getRelative(0, 0, 1).getType() == Material.LAVA || block.getRelative(0, 0, -1).getType() == Material.LAVA;
    }

    private void turnFloorToMagma(Player player) {
        Block feet = player.getLocation().getBlock();
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                if (x * x + z * z > 18) continue;
                for (int y = 1; y >= -3; y--) {
                    Block block = feet.getRelative(x, y, z);
                    if (!isReplaceable(block) || !block.getRelative(0, 1, 0).isPassable()) continue;
                    block.setType(Material.MAGMA_BLOCK);
                    break;
                }
            }
        }
    }

    private void flood(Player player) {
        Block head = player.getLocation().getBlock().getRelative(0, 1, 0);
        for (int x = -2; x <= 2; x += 2) {
            for (int z = -2; z <= 2; z += 2) {
                Block block = head.getRelative(x, 0, z);
                if (block.getType().isAir()) block.setType(Material.WATER);
            }
        }
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_BUCKET_EMPTY, 1f, 0.7f);
    }

    private boolean hasSpaceForGiant(Player player) {
        Block feet = player.getLocation().getBlock();
        for (int x = -1; x <= 1; x++) {
            for (int y = 0; y <= 5; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (!feet.getRelative(x, y, z).isPassable()) return false;
                }
            }
        }
        return true;
    }

    // Veraendert die Groesse fuer eine Minute. Der Modifier wird nicht gespeichert, nach einem Rejoin ist man wieder normal
    private class Resize extends BukkitRunnable {

        private final NamespacedKey key = new NamespacedKey(Main.getInstance(), "present_size");
        private final Player player;
        private int secondsLeft = 60;

        Resize(Player player, double change) {
            this.player = player;
            Resize previous = resizes.get(player.getUniqueId());
            if (previous != null) previous.end();

            AttributeInstance scale = player.getAttribute(Attribute.SCALE);
            if (scale == null) return;
            scale.addTransientModifier(new AttributeModifier(key, change, AttributeModifier.Operation.ADD_SCALAR));
            resizes.put(player.getUniqueId(), this);
            runTaskTimer(Main.getInstance(), 20L, 20L);
        }

        @Override
        public void run() {
            // Steckt der Kopf nach einem Teleport im Stein, sofort beenden, sonst erstickt man
            if (!player.isOnline() || isHeadStuck()) {
                end();
                return;
            }
            if (Main.getInstance().isRunning() && --secondsLeft <= 0) end();
        }

        // Minecraft prueft beim Ersticken die ganze Kopfbreite, nicht nur den Block am Auge
        private boolean isHeadStuck() {
            Location eye = player.getEyeLocation();
            double half = player.getWidth() / 2;
            int y = eye.getBlockY();
            for (int x = (int) Math.floor(eye.getX() - half); x <= (int) Math.floor(eye.getX() + half); x++) {
                for (int z = (int) Math.floor(eye.getZ() - half); z <= (int) Math.floor(eye.getZ() + half); z++) {
                    if (eye.getWorld().getBlockAt(x, y, z).getType().isOccluding()) return true;
                }
            }
            return false;
        }

        void end() {
            cancel();
            resizes.remove(player.getUniqueId(), this);
            AttributeInstance scale = player.getAttribute(Attribute.SCALE);
            if (scale != null) scale.removeModifier(key);
        }
    }
}
