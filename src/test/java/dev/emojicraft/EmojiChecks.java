package dev.emojicraft;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.bukkit.configuration.file.YamlConfiguration;

public final class EmojiChecks {
    private static int passed;

    public static void main(String[] args) throws Exception {
        check("configuración y límites estrictos", EmojiChecks::settings);
        check("menú opcional y compatible con configuraciones anteriores", EmojiChecks::optionalMenu);
        check("nombres y comandos reservados", EmojiChecks::names);
        check("diez muestras y PNG automático", EmojiChecks::registration);
        check("PNG inválido, truncado y con CRC modificado", EmojiChecks::invalidImages);
        check("límite de bytes, dimensiones y tamaño del catálogo", EmojiChecks::limits);
        check("nombres de archivo duplicados y rutas confinadas", EmojiChecks::duplicatesAndPaths);
        check("permisos generales y por emoji", EmojiChecks::permissions);
        check("duración, límite global y reemplazo activo", EmojiChecks::lifetime);
        check("cooldown compartido y control de reintentos", EmojiChecks::cooldown);
        check("recarga válida y descarte de YAML incorrecto", EmojiChecks::reload);
        check("limpieza por desconexión, visual perdido y apagado", EmojiChecks::cleanup);
        check("paleta, transparencia y proporción del PNG", EmojiChecks::palette);
        check("índices de mapa persistidos y rechazo de duplicados", EmojiChecks::mapState);
        check("GIF animados, transparencia, tiempos y nombres duplicados", EmojiChecks::animated);
        System.out.println("Resultado: " + passed + "/14 casos aprobados.");
    }

    private static void settings() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        Catalog.Settings defaults = Catalog.Settings.parse(yaml);
        require(defaults.maps() && defaults.cooldown() == 5 && defaults.duration() == 3);
        yaml.loadFromString("mode: text\ncooldown-seconds: 0\nview-distance: 12\nmax-active: 2");
        Catalog.Settings config = Catalog.Settings.parse(yaml);
        require(!config.maps() && config.cooldown() == 0 && config.viewDistance() == 12
            && config.maxActive() == 2);
        yaml.set("max-duration-seconds", 2);
        yaml.set("default-duration-seconds", 3);
        rejects(IllegalArgumentException.class, () -> Catalog.Settings.parse(yaml));
        yaml.set("default-duration-seconds", "1");
        rejects(IllegalArgumentException.class, () -> Catalog.Settings.parse(yaml));
    }

    private static void optionalMenu() throws Exception {
        var yaml = new YamlConfiguration();
        require(Catalog.Settings.parse(yaml).reactionMenuEnabled());
        yaml.loadFromString("reaction-menu-enabled: false");
        require(!Catalog.Settings.parse(yaml).reactionMenuEnabled());
        yaml.loadFromString("reaction-menu-enabled: true");
        require(Catalog.Settings.parse(yaml).reactionMenuEnabled());
        yaml.loadFromString("reaction-menu-enabled: no-es-un-booleano");
        rejects(IllegalArgumentException.class, () -> Catalog.Settings.parse(yaml));
    }

    private static void names() {
        require(Catalog.validId("fiesta_2") && Catalog.validId("a-b"));
        for (String invalid : List.of("", "foo bar", "../risa", "Risa", "risa.png", "rísá",
                "n".repeat(33), "help", "list", "preview", "reload")) {
            require(!Catalog.validId(invalid));
        }
    }

    private static void registration() throws Exception {
        withFixture(dir -> {
            Catalog initial = load(dir);
            require(initial.reactions().keySet().equals(Catalog.SAMPLES.keySet()));
            png(dir.resolve("emojis/gato.PNG"), 64, 32);
            Catalog updated = load(dir);
            var auto = updated.reactions().get("gato");
            require(auto != null && auto.duration() == 3 && auto.permission().isEmpty());
        });
    }

    private static void invalidImages() throws Exception {
        withFixture(dir -> {
            Path image = dir.resolve("emojis/malo.png");
            Files.writeString(image, "no es PNG");
            require(!load(dir).reactions().containsKey("malo"));
            png(image, 15, 15);
            byte[] original = Files.readAllBytes(image);
            Files.write(image, java.util.Arrays.copyOf(original, original.length - 5));
            require(!load(dir).reactions().containsKey("malo"));
            original[22] ^= 1;
            Files.write(image, original);
            require(!load(dir).reactions().containsKey("malo"));
            require(load(dir).reactions().size() == 10);
        });
    }

    private static void limits() throws Exception {
        withFixture(dir -> {
            png(dir.resolve("emojis/grande.png"), 513, 8);
            require(!load(dir).reactions().containsKey("grande"));
            Files.write(dir.resolve("emojis/pesado.png"), new byte[1048577]);
            List<String> warnings = new ArrayList<>();
            require(Catalog.load(dir, warnings::add).reactions().size() == 10 && warnings.size() == 2);
            Files.writeString(dir.resolve("config.yml"), "max-emojis: 3\n");
            require(load(dir).reactions().size() == 3);
            Files.writeString(dir.resolve("config.yml"), "map-pool-limit: 2\n");
            require(load(dir).reactions().size() == 2);
            for (int i = 0; i < 1024; i++) {
                Files.createFile(dir.resolve("emojis/x" + i + ".txt"));
            }
            rejects(IOException.class, () -> load(dir));
        });
    }

    private static void duplicatesAndPaths() throws Exception {
        withFixture(dir -> {
            Path upper = dir.resolve("emojis/GATO.png");
            Path lower = dir.resolve("emojis/gato.PNG");
            png(upper, 16, 16);
            boolean caseSensitive = !Files.exists(lower);
            if (caseSensitive) {
                png(lower, 16, 16);
                require(!load(dir).reactions().containsKey("gato"));
            } else {
                require(load(dir).reactions().containsKey("gato"));
            }
            Files.writeString(dir.resolve("emojis.yml"),
                "emojis:\n  risa: {}\n  risa: {}\n");
            rejects(org.bukkit.configuration.InvalidConfigurationException.class, () -> load(dir));
            png(dir.resolve("externo.png"), 16, 16);
            Files.writeString(dir.resolve("emojis.yml"),
                "emojis:\n  escape:\n    file: ../externo.png\n  reload:\n    file: ojos.png\n");
            rejects(IllegalArgumentException.class, () -> load(dir));
            Files.writeString(dir.resolve("emojis.yml"), "emojis:\n  escape:\n    file: ../externo.png\n");
            require(!load(dir).reactions().containsKey("escape"));
        });
    }

    private static void permissions() throws Exception {
        withFixture(dir -> {
            Files.writeString(dir.resolve("emojis.yml"),
                "emojis:\n  risa:\n    permission: emojicraft.use.risa\n    duration: 7\n");
            var entry = load(dir).reactions().get("risa");
            require(entry.duration() == 7);
            require(!entry.allowed(Set.of("emojicraft.use")::contains));
            require(!entry.allowed(Set.of("emojicraft.use.risa")::contains));
            require(entry.allowed(Set.of("emojicraft.use", "emojicraft.use.risa")::contains));
        });
    }

    private static void lifetime() {
        List<String> discarded = new ArrayList<>();
        var lives = new Lifetimes<String>(discarded::add);
        var id = UUID.randomUUID();
        var other = UUID.randomUUID();
        lives.add(id, "primero", 3, 0, 0);
        require(lives.hasRoom(id, 1) && !lives.hasRoom(other, 1));
        lives.add(id, "segundo", 2, 300, 0);
        require(discarded.equals(List.of("primero")));
        lives.tick(2299, visual -> true);
        require(!lives.hasRoom(other, 1));
        lives.tick(2300, visual -> true);
        require(lives.hasRoom(other, 1) && discarded.equals(List.of("primero", "segundo")));
    }

    private static void cooldown() {
        var lives = new Lifetimes<String>(visual -> {});
        var id = UUID.randomUUID();
        require(lives.admitAttempt(id, 0) && !lives.admitAttempt(id, 1) && lives.admitAttempt(id, 250));
        lives.add(id, "visual", 3, 250, 5);
        lives.remove(id);
        require(lives.remaining(id, 3250) == 2000);
        lives.tick(5250, visual -> true);
        require(lives.remaining(id, 5250) == 0);
    }

    private static void reload() throws Exception {
        withFixture(dir -> {
            Catalog before = load(dir);
            png(dir.resolve("emojis/nuevo.png"), 24, 24);
            Files.writeString(dir.resolve("emojis.yml"), "emojis: [");
            rejects(org.bukkit.configuration.InvalidConfigurationException.class, () -> load(dir));
            require(before.reactions().size() == 10);
            Files.writeString(dir.resolve("emojis.yml"), "emojis:\n  risa:\n    enabled: false\n");
            Catalog after = load(dir);
            require(!after.reactions().containsKey("risa") && after.reactions().containsKey("nuevo"));
        });
    }

    private static void cleanup() {
        List<String> discarded = new ArrayList<>();
        var lives = new Lifetimes<String>(discarded::add);
        var a = UUID.randomUUID();
        var b = UUID.randomUUID();
        var c = UUID.randomUUID();
        lives.add(a, "salida", 3, 100, 5);
        lives.remove(a);
        lives.remove(a);
        lives.add(b, "perdido", 3, 100, 5);
        lives.tick(125, visual -> false);
        lives.add(c, "apagado", 3, 100, 5);
        lives.clearVisuals();
        lives.clearVisuals();
        require(discarded.equals(List.of("salida", "perdido", "apagado")));
    }

    private static void palette() throws Exception {
        withFixture(dir -> {
            Path image = dir.resolve("emojis/ancho.png");
            png(image, 64, 32);
            var reaction = load(dir).reactions().get("ancho");
            byte[] colors = MapPool.quantize(reaction.image().frames()[0], new HashMap<>());
            require(colors.length == 128 * 128 && colors[0] == 0);
            require(colors[64 * 128 + 64] != 0 && colors[12 * 128 + 64] == 0);
        });
    }

    private static void mapState() throws Exception {
        withFixture(dir -> {
            Path state = dir.resolve("maps.dat");
            UUID world = UUID.randomUUID();
            Files.writeString(state, world + "\n8\n9\n");
            new MapPool(state);
            Files.writeString(state, world + "\n8\n8\n");
            rejects(IOException.class, () -> new MapPool(state));
        });
    }

    private static void animated() throws Exception {
        withFixture(dir -> {
            for (String id : List.of("corazon_latido", "calavera_rebote", "estrella_brillo")) {
                copyResource(dir, "emojis/" + id + ".gif");
            }
            Files.writeString(dir.resolve("emojis/roto.gif"), "GIF89a");
            var catalog = load(dir);
            require(catalog.reactions().size() == 13);
            for (String id : List.of("corazon_latido", "calavera_rebote", "estrella_brillo")) {
                var animation = MapPool.Animation.from(catalog.reactions().get(id).image(), new HashMap<>());
                require(animation.pixels().length > 2 && animation.pixels()[0][0] == 0);
                require(animation.frameAt(0) == 0 && animation.frameAt(animation.ends()[0]) == 1);
                require(animation.frameAt(animation.ends()[animation.ends().length - 1]) == 0);
                require(!java.util.Arrays.equals(animation.pixels()[0], animation.pixels()[2]));
            }
            png(dir.resolve("emojis/estrella_brillo.png"), 24, 24);
            require(!load(dir).reactions().containsKey("estrella_brillo"));
        });
    }

    private static Catalog load(Path dir) throws Exception {
        return Catalog.load(dir, warning -> {});
    }

    private static void png(Path path, int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var g = image.createGraphics();
        try {
            g.setColor(Color.RED);
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
        ImageIO.write(image, "PNG", path.toFile());
    }

    private static void withFixture(Fixture use) throws Exception {
        Path root = Files.createTempDirectory("emojicraft-test-");
        try {
            Files.createDirectory(root.resolve("emojis"));
            for (String resource : List.of("config.yml", "emojis.yml")) {
                copyResource(root, resource);
            }
            for (String id : Catalog.SAMPLES.keySet()) {
                copyResource(root, "emojis/" + id + ".png");
            }
            use.run(root);
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
    }

    private static void copyResource(Path root, String name) throws IOException {
        try (var source = EmojiChecks.class.getClassLoader().getResourceAsStream(name)) {
            require(source != null);
            Files.copy(source, root.resolve(name));
        }
    }

    private static void rejects(Class<? extends Exception> type, Check action) throws Exception {
        try {
            action.run();
        } catch (Exception ex) {
            if (type.isInstance(ex)) {
                return;
            }
            throw ex;
        }
        throw new AssertionError("Se esperaba " + type.getSimpleName());
    }

    private static void check(String name, Check test) throws Exception {
        try {
            test.run();
        } catch (Exception | AssertionError ex) {
            throw new AssertionError("Falló: " + name, ex);
        }
        passed++;
        System.out.println("OK  " + name);
    }

    private static void require(boolean condition) {
        if (!condition) {
            throw new AssertionError();
        }
    }

    @FunctionalInterface private interface Check { void run() throws Exception; }
    @FunctionalInterface private interface Fixture { void run(Path path) throws Exception; }
}

