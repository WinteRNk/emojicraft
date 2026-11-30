package dev.emojicraft;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.Vector3f;

final class Visual {
    private final EmojiCraft plugin;
    private final Player owner;
    private final boolean preview;
    private final int radius;
    private final long start;
    private final long end;
    private final MapPool.Entry map;
    private record Frame(ItemFrame entity, int x, int y, int z) {
        boolean at(Location position) {
            return x == position.getBlockX() && y == position.getBlockY() && z == position.getBlockZ();
        }
    }

    private final Map<BlockFace, Frame> frames = new EnumMap<>(BlockFace.class);
    private final Map<UUID, Entity> visible = new HashMap<>();
    private TextDisplay text;

    Visual(EmojiCraft plugin, Player owner, boolean preview, Catalog.Reaction reaction,
           MapPool.Entry map, int radius, long now) {
        this.plugin = plugin;
        this.owner = owner;
        this.preview = preview;
        this.radius = radius;
        this.start = now;
        this.end = now + reaction.duration() * 1000L;
        this.map = map;
        if (map == null) {
            Location location = position(now);
            text = owner.getWorld().spawn(location, TextDisplay.class, entity -> {
                initialize(entity);
                entity.text(Component.text(reaction.symbol(), TextColor.color(255, 220, 91)));
                entity.setBillboard(Display.Billboard.CENTER);
                entity.setBackgroundColor(Color.fromARGB(0));
                entity.setShadowed(true);
                entity.setTeleportDuration(2);
                entity.setViewRange(2.0f);
            });
        }
    }

    private void initialize(Entity entity) {
        entity.setPersistent(false);
        entity.setVisibleByDefault(false);
        entity.setInvulnerable(true);
        entity.setGravity(false);
        entity.addScoreboardTag(EmojiCraft.TAG);
    }

    private Location position(long now) {
        double progress = Math.min(1, Math.max(0, now - start) / 260.0);
        double rise = 0.23 * (1 - Math.pow(1 - progress, 2));
        Location location = owner.getEyeLocation().add(0, (map == null ? 0.78 : 0.98) + rise, 0);
        location.setYaw(0);
        location.setPitch(0);
        return location;
    }

    boolean update(long now) {
        if (!owner.isOnline() || owner.isDead()) {
            return false;
        }
        Location location = position(now);
        if (text != null) {
            if (!move(text, location)) {
                return false;
            }
            updateText(now);
        }

        Set<UUID> current = new HashSet<>();
        var viewers = preview ? java.util.List.of(owner) : owner.getWorld().getNearbyPlayers(location, radius);
        for (Player viewer : viewers) {
            Location observer = viewer.getEyeLocation();
            if (observer.distanceSquared(location) > radius * radius || !viewer.canSee(owner)) {
                continue;
            }
            current.add(viewer.getUniqueId());
            Entity desired = text != null ? text : frame(face(location, observer, viewer), location);
            Entity previous = visible.get(viewer.getUniqueId());
            if (map != null) map.layer().send(map.view(), viewer, now, previous == null);
            if (desired == previous) {
                continue;
            }
            if (previous != null) {
                viewer.hideEntity(plugin, previous);
            }
            viewer.showEntity(plugin, desired);
            visible.put(viewer.getUniqueId(), desired);
        }
        Iterator<Map.Entry<UUID, Entity>> it = visible.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            if (!current.contains(entry.getKey())) {
                Player viewer = plugin.getServer().getPlayer(entry.getKey());
                if (viewer != null) {
                    viewer.hideEntity(plugin, entry.getValue());
                }
                it.remove();
            }
        }
        if (map != null) {
            Set<Entity> used = new HashSet<>(visible.values());
            Iterator<Map.Entry<BlockFace, Frame>> directions = frames.entrySet().iterator();
            while (directions.hasNext()) {
                var entry = directions.next();
                Frame frame = entry.getValue();
                if (!used.contains(frame.entity())) {
                    frame.entity().remove();
                    directions.remove();
                } else if (!frame.entity().isValid()) {
                    return false;
                } else if (!frame.at(location)) {
                    if (!frame.entity().teleport(framePosition(location, entry.getKey()))) {
                        return false;
                    }
                    entry.setValue(tracked(frame.entity(), location));
                }
            }
        }
        return true;
    }

    private static boolean move(Entity entity, Location position) {
        if (!entity.isValid() || entity.getWorld() != position.getWorld()) {
            return false;
        }
        return entity.getLocation().distanceSquared(position) < 0.0001 || entity.teleport(position);
    }

    private void updateText(long now) {
        float scale = 1.25f + 0.65f * Math.min(1, (now - start) / 230f);
        float opacity = Math.min(1, (end - now) / 280f);
        Transformation current = text.getTransformation();
        text.setTransformation(new Transformation(current.getTranslation(),
            current.getLeftRotation(), new Vector3f(scale), current.getRightRotation()));
        text.setInterpolationDelay(0);
        text.setInterpolationDuration(2);
        text.setTextOpacity((byte) Math.max(5, Math.round(255 * opacity)));
    }

    private ItemFrame frame(BlockFace face, Location position) {
        return frames.computeIfAbsent(face, direction -> tracked(owner.getWorld().spawn(
            framePosition(position, direction), GlowItemFrame.class, entity -> {
                initialize(entity);
                entity.setFixed(true);
                entity.setVisible(false);
                if (!entity.setFacingDirection(direction, true)) {
                    throw new IllegalStateException("Paper rechazó la orientación del marco");
                }
                entity.setItem(map.item(), false);
                entity.setItemDropChance(0);
            }), position)).entity();
    }

    private static Frame tracked(ItemFrame frame, Location position) {
        return new Frame(frame, position.getBlockX(), position.getBlockY(), position.getBlockZ());
    }

    private static Location framePosition(Location position, BlockFace face) {
        Location shifted = position.clone();
        shifted.setDirection(face.getDirection());
        return shifted;
    }

    private static BlockFace face(Location position, Location observer, Player viewer) {
        double dx = observer.getX() - position.getX();
        double dz = observer.getZ() - position.getZ();
        if (Math.abs(dx) + Math.abs(dz) < 0.2) {
            var forward = viewer.getLocation().getDirection();
            dx = -forward.getX();
            dz = -forward.getZ();
        }
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx < 0 ? BlockFace.WEST : BlockFace.EAST;
        }
        return dz < 0 ? BlockFace.NORTH : BlockFace.SOUTH;
    }

    void remove() {
        if (text != null) {
            text.remove();
        }
        for (Frame frame : frames.values()) {
            frame.entity().remove();
        }
        frames.clear();
        visible.clear();
    }
}

