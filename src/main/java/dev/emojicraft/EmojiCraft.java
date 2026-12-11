package dev.emojicraft;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class EmojiCraft extends JavaPlugin implements Listener {
    static final String TAG = "emojicraft_visual";
    private static final String RELOAD = "emojicraft.admin.reload";
    private static final String PREVIEW = "emojicraft.admin.preview";
    private final Lifetimes<Visual> lifetimes = new Lifetimes<>(Visual::remove);
    private Catalog catalog;
    private ReactionMenu reactionMenu;
    private Map<String, MapPool.Entry> maps = Map.of();
    private MapPool pool;
    private BukkitTask ticker;
    private boolean reloading;

    @Override
    public void onEnable() {
        try {
            Path dir = getDataFolder().toPath();
            installDefaults(dir);
            Catalog initial = Catalog.load(dir, getLogger()::warning);
            apply(initial, preparePixels(initial));
        } catch (Exception ex) {
            getLogger().log(Level.SEVERE, "EmojiCraft no pudo iniciar.", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        reactionMenu = new ReactionMenu(this, this::availableReactions, (player, id) -> show(player, id, false));
        getServer().getPluginManager().registerEvents(reactionMenu, this);
        getServer().getWorlds().forEach(world -> world.getEntities().forEach(this::removeOrphan));
        ticker = getServer().getScheduler().runTaskTimer(this, () -> {
            long tickTime = now();
            lifetimes.tick(tickTime, visual -> {
                try {
                    return visual.update(tickTime);
                } catch (RuntimeException ex) {
                    getLogger().log(Level.WARNING, "Se retiró una reacción que no pudo actualizarse.", ex);
                    return false;
                }
            });
        }, 1, 2);
        getLogger().info("Emojis disponibles: " + catalog.reactions().size());
    }

    private void installDefaults(Path dir) throws Exception {
        saveDefaultConfig();
        if (!Files.exists(dir.resolve("emojis.yml"), LinkOption.NOFOLLOW_LINKS)) {
            saveResource("emojis.yml", false);
        }
        Path folder = dir.resolve("emojis");
        if (!Files.exists(folder, LinkOption.NOFOLLOW_LINKS)) {
            Files.createDirectory(folder);
            for (String id : Catalog.SAMPLES.keySet()) {
                saveResource("emojis/" + id + ".png", false);
            }
        }
        Path marker = dir.resolve(".gif-samples-0.2");
        if (Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS)
                && Files.notExists(marker, LinkOption.NOFOLLOW_LINKS)) {
            for (String name : List.of("corazon_latido.gif", "calavera_rebote.gif", "estrella_brillo.gif")) {
                if (Files.notExists(folder.resolve(name), LinkOption.NOFOLLOW_LINKS)) {
                    saveResource("emojis/" + name, false);
                }
            }
            Files.createFile(marker);
        }
    }

    @Override
    public void onDisable() {
        if (reactionMenu != null) {
            reactionMenu.closeOpenMenus();
        }
        if (ticker != null) {
            ticker.cancel();
        }
        lifetimes.clearVisuals();
        if (pool != null) {
            pool.detach();
        }
    }

    private static long now() {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    private static Map<String, MapPool.Animation> preparePixels(Catalog next) {
        Map<String, MapPool.Animation> pixels = new TreeMap<>();
        if (next.settings().maps()) {
            Map<Integer, Byte> palette = new HashMap<>();
            next.reactions().forEach((id, reaction) ->
                pixels.put(id, MapPool.Animation.from(reaction.image(), palette)));
        }
        return pixels;
    }

    private void apply(Catalog next, Map<String, MapPool.Animation> pixels) throws Exception {
        if (pool == null && !pixels.isEmpty()) {
            pool = new MapPool(getDataFolder().toPath().resolve("maps.dat"));
        }
        Map<String, MapPool.Entry> prepared = pool == null ? Map.of() : pool.prepare(pixels);
        if (pool != null) {
            try {
                pool.activate(prepared);
            } catch (RuntimeException ex) {
                try {
                    pool.activate(maps);
                } catch (RuntimeException rollback) {
                    ex.addSuppressed(rollback);
                }
                throw ex;
            }
        }
        lifetimes.clearVisuals();
        maps = prepared;
        catalog = next;
        if (reactionMenu != null && !next.settings().reactionMenuEnabled()) {
            reactionMenu.closeOpenMenus();
        }
    }

    private void reload(CommandSender sender) {
        if (reloading) {
            sender.sendMessage("Ya hay una recarga en curso.");
            return;
        }
        reloading = true;
        sender.sendMessage("Validando configuración e imágenes…");
        getServer().getScheduler().runTaskAsynchronously(this, () -> {
            try {
                Catalog next = Catalog.load(getDataFolder().toPath(), getLogger()::warning);
                Map<String, MapPool.Animation> pixels = preparePixels(next);
                getServer().getScheduler().runTask(this, () -> {
                    try {
                        apply(next, pixels);
                        sender.sendMessage("EmojiCraft recargado. Emojis disponibles: " + next.reactions().size());
                    } catch (Exception ex) {
                        failedReload(sender, ex);
                    } finally {
                        reloading = false;
                    }
                });
            } catch (Exception ex) {
                if (isEnabled()) {
                    getServer().getScheduler().runTask(this, () -> {
                        reloading = false;
                        failedReload(sender, ex);
                    });
                }
            }
        });
    }

    private void failedReload(CommandSender sender, Exception ex) {
        getLogger().log(Level.WARNING, "Recarga rechazada.", ex);
        sender.sendMessage("No se pudo recargar EmojiCraft. Revisa la consola.");
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 && label.equalsIgnoreCase("ec") && catalog.settings().reactionMenuEnabled()
                && sender instanceof Player player) {
            reactionMenu.open(player);
            return true;
        }
        String action = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (action) {
            case "help" -> help(sender);
            case "list" -> {
                list(sender);
            }
            case "reload" -> {
                if (sender.hasPermission(RELOAD)) {
                    reload(sender);
                } else {
                    sender.sendMessage("No tienes permiso para recargar EmojiCraft.");
                }
            }
            case "preview" -> {
                if (!sender.hasPermission(PREVIEW)) {
                    sender.sendMessage("No tienes permiso para previsualizar.");
                } else if (args.length != 2) {
                    sender.sendMessage("Uso: /emoji preview <nombre>");
                } else {
                    show(sender, args[1].toLowerCase(Locale.ROOT), true);
                }
            }
            default -> {
                if (args.length == 1) {
                    show(sender, action, false);
                } else {
                    help(sender);
                }
            }
        }
        return true;
    }

    private void show(CommandSender sender, String id, boolean preview) {
        if (!(sender instanceof Player player) || player.isDead()) {
            sender.sendMessage("Necesitas estar dentro del mundo para mostrar un emoji.");
            return;
        }
        long now = now();
        var uuid = player.getUniqueId();
        if (!lifetimes.admitAttempt(uuid, now)) {
            return;
        }
        Catalog.Reaction reaction = catalog.reactions().get(id);
        if (reaction == null) {
            sender.sendMessage("Emoji desconocido. Usa /emoji list.");
            return;
        }
        if (!reaction.allowed(player::hasPermission)) {
            sender.sendMessage("No tienes permiso para este emoji.");
            return;
        }
        long remaining = lifetimes.remaining(uuid, now);
        if (remaining > 0) {
            sender.sendMessage("Espera " + ((remaining + 999) / 1000) + " s para otra reacción.");
            return;
        }
        if (!lifetimes.hasRoom(uuid, catalog.settings().maxActive())) {
            sender.sendMessage("Hay demasiadas reacciones activas. Intenta en un momento.");
            return;
        }
        Visual visual = null;
        try {
            visual = new Visual(this, player, preview, reaction, maps.get(id),
                catalog.settings().viewDistance(), now);
            if (!visual.update(now)) {
                throw new IllegalStateException("La entidad visual no quedó disponible.");
            }
            lifetimes.add(uuid, visual, reaction.duration(), now, catalog.settings().cooldown());
        } catch (RuntimeException ex) {
            if (visual != null) {
                visual.remove();
            }
            sender.sendMessage("No se pudo mostrar el emoji.");
            getLogger().log(Level.WARNING, "No se pudo mostrar " + id, ex);
        }
    }

    private void list(CommandSender sender) {
        List<String> names = available(sender);
        if (names.isEmpty()) {
            sender.sendMessage("No tienes emojis disponibles.");
            return;
        }
        var line = Component.text().append(Component.text("Emojis: "));
        for (int i = 0; i < names.size(); i++) {
            if (i > 0) {
                line.append(Component.text(", "));
            }
            Catalog.Reaction reaction = catalog.reactions().get(names.get(i));
            line.append(Component.text(reaction.id()).hoverEvent(Component.text(reaction.label())));
        }
        sender.sendMessage(line.build());
    }

    private List<String> available(CommandSender sender) {
        return availableReactions(sender).stream().map(Catalog.Reaction::id).toList();
    }

    private List<Catalog.Reaction> availableReactions(CommandSender sender) {
        return catalog.reactions().values().stream().filter(r -> r.allowed(sender::hasPermission)).toList();
    }

    private void help(CommandSender sender) {
        if (sender instanceof Player && catalog.settings().reactionMenuEnabled()) {
            sender.sendMessage("/ec · Abre el menú de reacciones.");
        }
        sender.sendMessage("/emoji <nombre> · /emoji list · /emoji help");
        if (sender.hasPermission(PREVIEW)) {
            sender.sendMessage("/emoji preview <nombre> · En tercera persona puedes ver tu reacción.");
        }
        if (sender.hasPermission(RELOAD)) {
            sender.sendMessage("/emoji reload · Recarga las imágenes y el YAML.");
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            result.addAll(available(sender));
            result.add("help");
            result.add("list");
            if (sender.hasPermission(RELOAD)) {
                result.add("reload");
            }
            if (sender.hasPermission(PREVIEW)) {
                result.add("preview");
            }
        } else if (args.length == 2 && args[0].equalsIgnoreCase("preview")
                && sender.hasPermission(PREVIEW)) {
            result.addAll(available(sender));
        } else {
            return List.of();
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return result.stream().filter(name -> name.startsWith(prefix)).sorted().toList();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent event) {
        if (event.getFrom().getWorld() != event.getTo().getWorld()
                || event.getFrom().distanceSquared(event.getTo()) > 16) {
            lifetimes.remove(event.getPlayer().getUniqueId());
        }
    }

    @EventHandler public void worldChange(PlayerChangedWorldEvent event) {
        lifetimes.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler public void quit(PlayerQuitEvent event) {
        lifetimes.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler public void death(PlayerDeathEvent event) {
        lifetimes.remove(event.getEntity().getUniqueId());
    }

    @EventHandler public void frameInteract(PlayerInteractEntityEvent event) {
        if (owned(event.getRightClicked())) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void damage(EntityDamageByEntityEvent event) {
        if (owned(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void frameBreak(HangingBreakEvent event) {
        if (owned(event.getEntity())) {
            event.setCancelled(true);
        }
    }

    @EventHandler public void loaded(EntitiesLoadEvent event) {
        event.getEntities().forEach(this::removeOrphan);
    }

    private void removeOrphan(Entity entity) {
        if (owned(entity)) {
            entity.remove();
        }
    }

    private static boolean owned(Entity entity) {
        return (entity instanceof ItemFrame || entity instanceof TextDisplay)
            && entity.getScoreboardTags().contains(TAG);
    }
}

