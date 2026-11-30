package dev.emojicraft;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

final class MapPool {
    private final Path stateFile;
    private final List<Integer> ids = new ArrayList<>();
    private final Map<Integer, Layer> attached = new HashMap<>();
    private UUID anchor;

    MapPool(Path stateFile) throws IOException {
        this.stateFile = stateFile;
        if (!Files.exists(stateFile, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        if (!Files.isRegularFile(stateFile, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                || Files.size(stateFile) > 4096) {
            throw new IOException("maps.dat inválido");
        }
        var lines = Files.readAllLines(stateFile);
        if (lines.isEmpty() || lines.size() > 257) {
            throw new IOException("maps.dat inválido");
        }
        anchor = UUID.fromString(lines.getFirst());
        var seen = new HashSet<Integer>();
        for (String line : lines.subList(1, lines.size())) {
            int id = Integer.parseInt(line);
            if (id < 0 || !seen.add(id)) {
                throw new IOException("ID inválido o duplicado en maps.dat");
            }
            ids.add(id);
        }
    }

    record Entry(MapView view, ItemStack item, Layer layer) {}

    Map<String, Entry> prepare(Map<String, Animation> pixels) throws IOException {
        if (pixels.isEmpty()) {
            return Map.of();
        }
        World world = anchor == null ? Bukkit.getWorlds().getFirst() : Bukkit.getWorld(anchor);
        if (world == null) {
            throw new IOException("No está cargado el mundo asociado a maps.dat");
        }
        anchor = world.getUID();
        Map<String, Entry> prepared = new HashMap<>();
        int slot = 0;
        for (var entry : pixels.entrySet()) {
            MapView view;
            if (slot < ids.size()) {
                view = Bukkit.getMap(ids.get(slot));
                if (view == null) {
                    throw new IOException("Falta el mapa " + ids.get(slot) + " del mundo original");
                }
            } else {
                view = Bukkit.createMap(world);
                ids.add(view.getId());
                try {
                    save();
                } catch (IOException ex) {
                    // Keep the allocated slot in memory so a retry can persist it.
                    throw new IOException("No se pudo guardar maps.dat", ex);
                }
            }
            slot++;
            ItemStack item = new ItemStack(Material.FILLED_MAP);
            MapMeta meta = (MapMeta) item.getItemMeta();
            meta.setMapView(view);
            item.setItemMeta(meta);
            prepared.put(entry.getKey(), new Entry(view, item, new Layer(entry.getValue())));
        }
        save();
        return Map.copyOf(prepared);
    }

    void activate(Map<String, Entry> prepared) {
        detach();
        for (Entry entry : prepared.values()) {
            MapView view = entry.view();
            for (MapRenderer renderer : view.getRenderers()) {
                view.removeRenderer(renderer);
            }
            view.setTrackingPosition(false);
            view.setUnlimitedTracking(false);
            view.setLocked(true);
            view.addRenderer(entry.layer());
            attached.put(view.getId(), entry.layer());
        }
    }

    void detach() {
        attached.forEach((id, layer) -> {
            MapView view = Bukkit.getMap(id);
            if (view != null) {
                view.removeRenderer(layer);
            }
        });
        attached.clear();
    }

    private void save() throws IOException {
        Path temporary = Files.createTempFile(stateFile.getParent(), "emoji-maps-", ".tmp");
        try {
            List<String> lines = new ArrayList<>();
            lines.add(anchor.toString());
            ids.forEach(id -> lines.add(id.toString()));
            Files.write(temporary, lines);
            Files.move(temporary, stateFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    @SuppressWarnings({"deprecation", "removal"})
    static byte[] quantize(BufferedImage image, Map<Integer, Byte> paletteCache) {
        byte[] pixels = new byte[Catalog.MAP_SIZE * Catalog.MAP_SIZE];
        for (int y = 0; y < Catalog.MAP_SIZE; y++) {
            for (int x = 0; x < Catalog.MAP_SIZE; x++) {
                int argb = image.getRGB(x, y);
                if ((argb >>> 24) < 128) {
                    continue;
                }
                // A reduced RGB key bounds cache memory across a full reload.
                int rgb = argb & 0x00F8F8F8;
                pixels[y * Catalog.MAP_SIZE + x] = paletteCache.computeIfAbsent(rgb,
                    color -> MapPalette.matchColor((color >> 16) & 255, (color >> 8) & 255, color & 255));
            }
        }
        return pixels;
    }

    record Animation(byte[][] pixels, long[] ends) {
        static Animation from(EmojiImage image, Map<Integer, Byte> palette) {
            byte[][] frames = new byte[image.frames().length][];
            for (int i = 0; i < frames.length; i++) {
                frames[i] = quantize(image.frames()[i], palette);
            }
            return new Animation(frames, image.ends());
        }

        int frameAt(long elapsed) {
            long phase = Math.floorMod(elapsed, ends[ends.length - 1]);
            int index = java.util.Arrays.binarySearch(ends, phase + 1);
            return index >= 0 ? index : -index - 1;
        }
    }

    static final class Layer extends MapRenderer {
        private final Animation animation;
        private final Set<UUID> sent = new HashSet<>();
        private long epoch;
        private long lastUsed = Long.MIN_VALUE;
        private long lastChange;
        private int frame;
        private byte[] painted;

        Layer(Animation animation) {
            super(false);
            this.animation = animation;
        }

        void send(MapView map, Player viewer, long now, boolean entering) {
            if (animation.pixels().length == 1) {
                if (entering) viewer.sendMap(map);
                return;
            }
            if (lastUsed == Long.MIN_VALUE || now - lastUsed >= 1000) {
                epoch = now;
                lastChange = now;
                frame = 0;
                sent.clear();
            } else if (now - lastChange >= 125) {
                int next = animation.frameAt(now - epoch);
                if (next != frame) {
                    frame = next;
                    lastChange = now;
                    sent.clear();
                }
            }
            lastUsed = now;
            if (sent.add(viewer.getUniqueId()) || entering) viewer.sendMap(map);
        }

        @Override
        @SuppressWarnings({"deprecation", "removal"})
        public void render(MapView map, MapCanvas canvas, Player player) {
            byte[] pixels = animation.pixels()[frame];
            if (painted == pixels) return;
            if (painted == null) canvas.setCursors(new org.bukkit.map.MapCursorCollection());
            for (int i = 0; i < pixels.length; i++) {
                if (painted == null || painted[i] != pixels[i]) {
                    canvas.setPixel(i % Catalog.MAP_SIZE, i / Catalog.MAP_SIZE, pixels[i]);
                }
            }
            painted = pixels;
        }
    }
}
