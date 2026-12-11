package dev.emojicraft;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;

/** The inventory picker only selects IDs; EmojiCraft owns reaction validation and playback. */
final class ReactionMenu implements Listener {
    private static final int PAGE_SIZE = 45;
    private static final int PREVIOUS = 45;
    private static final int NEXT = 53;
    private final Plugin plugin;
    private final Function<Player, List<Catalog.Reaction>> available;
    private final BiConsumer<Player, String> play;

    ReactionMenu(Plugin plugin, Function<Player, List<Catalog.Reaction>> available,
                 BiConsumer<Player, String> play) {
        this.plugin = plugin;
        this.available = available;
        this.play = play;
    }

    void open(Player player) {
        open(player, 0);
    }

    void closeOpenMenus() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Page) {
                player.closeInventory();
            }
        }
    }

    private void open(Player player, int requestedPage) {
        var reactions = available.apply(player);
        if (reactions.isEmpty()) {
            player.sendMessage("No tienes emojis disponibles.");
            return;
        }
        int pages = 1 + (reactions.size() - 1) / PAGE_SIZE;
        int page = Math.clamp(requestedPage, 0, pages - 1);
        int start = page * PAGE_SIZE;
        var entries = reactions.subList(start, Math.min(start + PAGE_SIZE, reactions.size()));
        var menu = new Page(page, pages, entries);
        player.openInventory(menu.getInventory());
    }

    @EventHandler(ignoreCancelled = true)
    public void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Page page)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClick() != ClickType.LEFT && event.getClick() != ClickType.RIGHT) {
            return;
        }
        int slot = event.getRawSlot();
        if (slot >= 0 && slot < page.ids.size()) {
            String id = page.ids.get(slot);
            afterClick(player, top, () -> {
                player.closeInventory();
                play.accept(player, id);
            });
        } else if (slot == PREVIOUS && page.index > 0) {
            afterClick(player, top, () -> open(player, page.index - 1));
        } else if (slot == NEXT && page.index + 1 < page.total) {
            afterClick(player, top, () -> open(player, page.index + 1));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Page) {
            event.setCancelled(true);
        }
    }

    private void afterClick(Player player, Inventory top, Runnable action) {
        // Bukkit disallows opening or closing inventory inside InventoryClickEvent.
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.getOpenInventory().getTopInventory().equals(top)) {
                action.run();
            }
        });
    }

    private static Material icon(String id) {
        return switch (id) {
            case "amor", "corazon_latido" -> Material.POPPY;
            case "calavera", "calavera_rebote" -> Material.SKELETON_SKULL;
            case "genial", "estrella_brillo" -> Material.NETHER_STAR;
            case "llorar" -> Material.GHAST_TEAR;
            case "enojo" -> Material.BLAZE_POWDER;
            case "fiesta" -> Material.FIREWORK_ROCKET;
            case "ojos" -> Material.ENDER_EYE;
            case "risa" -> Material.SUNFLOWER;
            default -> Material.PAPER;
        };
    }

    private static ItemStack button(Material material, String label, String command) {
        var item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(label));
            if (command != null) {
                meta.lore(List.of(Component.text(command)));
            }
        });
        return item;
    }

    private static final class Page implements InventoryHolder {
        private final int index;
        private final int total;
        private final List<String> ids;
        private final Inventory inventory;

        Page(int index, int total, List<Catalog.Reaction> entries) {
            this.index = index;
            this.total = total;
            this.ids = entries.stream().map(Catalog.Reaction::id).toList();
            this.inventory = Bukkit.createInventory(this, 54, Component.text("Reacciones • " + (index + 1) + "/" + total));
            for (int i = 0; i < entries.size(); i++) {
                var entry = entries.get(i);
                inventory.setItem(i, button(icon(entry.id()), entry.label(), "/ec " + entry.id()));
            }
            if (index > 0) {
                inventory.setItem(PREVIOUS, button(Material.ARROW, "Página anterior", null));
            }
            if (index + 1 < total) {
                inventory.setItem(NEXT, button(Material.ARROW, "Página siguiente", null));
            }
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }
}
