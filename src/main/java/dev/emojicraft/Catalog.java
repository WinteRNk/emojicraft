package dev.emojicraft;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

record Catalog(Settings settings, Map<String, Reaction> reactions) {
    static final int MAP_SIZE = 128;
    private static final long MAX_YAML_BYTES = 262144;
    private static final int MAX_DIRECTORY_ENTRIES = 1024;
    private static final Pattern ID = Pattern.compile("[a-z0-9][a-z0-9_-]{0,31}");
    private static final Pattern PERMISSION = Pattern.compile("[a-z0-9_-]+(?:\\.[a-z0-9_-]+)+");
    static final Set<String> RESERVED = Set.of("help", "list", "reload", "preview");
    static final Map<String, String> SAMPLES = Map.of(
        "risa", "☺", "amor", "♥", "llorar", "☂", "enojo", "⚡",
        "calavera", "☠", "genial", "★", "ojos", "◉◉",
        "aplauso", "♪", "fiesta", "✦", "interrogacion", "?");

    record Settings(boolean maps, int cooldown, int duration, int maxDuration,
                    int viewDistance, int maxEmojis, int maxActive, int maxBytes,
                    int maxDimension, int mapPoolLimit, boolean reactionMenuEnabled) {
        static Settings parse(ConfigurationSection config) {
            String mode = string(config, "mode", "map");
            if (!mode.equals("map") && !mode.equals("text")) {
                throw new IllegalArgumentException("mode debe ser map o text");
            }
            int maximum = integer(config, "max-duration-seconds", 10, 1, 60);
            if (config.contains("reaction-menu-enabled") && !config.isBoolean("reaction-menu-enabled")) {
                throw new IllegalArgumentException("reaction-menu-enabled debe ser true o false");
            }
            return new Settings(mode.equals("map"),
                integer(config, "cooldown-seconds", 5, 0, 300),
                integer(config, "default-duration-seconds", Math.min(3, maximum), 1, maximum), maximum,
                integer(config, "view-distance", 24, 4, 32),
                integer(config, "max-emojis", 64, 1, 128),
                integer(config, "max-active", 24, 1, 64),
                integer(config, "max-png-bytes", 1048576, 128, 2097152),
                integer(config, "max-png-dimension", 512, 16, 1024),
                integer(config, "map-pool-limit", 128, 1, 256),
                config.getBoolean("reaction-menu-enabled", true));
        }
    }

    record Reaction(String id, String label, String permission, int duration,
                    String symbol, EmojiImage image) {
        boolean allowed(java.util.function.Predicate<String> hasPermission) {
            return hasPermission.test("emojicraft.use")
                && (permission.isEmpty() || hasPermission.test(permission));
        }
    }

    static boolean validId(String id) {
        return ID.matcher(id).matches() && !RESERVED.contains(id);
    }

    static Catalog load(Path dir, Consumer<String> warning) throws Exception {
        Settings settings = Settings.parse(yaml(dir.resolve("config.yml")));
        YamlConfiguration options = yaml(dir.resolve("emojis.yml"));
        ConfigurationSection entries = options.getConfigurationSection("emojis");
        if (entries == null && options.contains("emojis")) {
            throw new IllegalArgumentException("emojis debe ser una sección YAML");
        }
        Path images = dir.resolve("emojis");
        if (!Files.isDirectory(images, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("La carpeta emojis/ debe ser un directorio local.");
        }

        Map<String, Path> candidates = findImages(images, warning);
        Map<String, String> files = new TreeMap<>();
        candidates.forEach((id, path) -> files.put(id, path.getFileName().toString()));
        if (entries != null) {
            for (String id : entries.getKeys(false)) {
                if (!validId(id) || !entries.isConfigurationSection(id)) {
                    throw new IllegalArgumentException("Entrada YAML inválida: " + clean(id, 80));
                }
                files.putIfAbsent(id, id + ".png");
            }
        }

        Map<String, Reaction> result = new TreeMap<>();
        Map<String, EmojiImage> decoded = new TreeMap<>();
        Set<String> attempted = new HashSet<>();
        int frameBudget = 600;
        int limit = settings.maps ? Math.min(settings.maxEmojis, settings.mapPoolLimit) : settings.maxEmojis;
        for (var entry : files.entrySet()) {
            String id = entry.getKey();
            ConfigurationSection props = entries == null ? null : entries.getConfigurationSection(id);
            if (props != null && props.contains("enabled")) {
                if (!props.isBoolean("enabled")) {
                    throw new IllegalArgumentException("enabled debe ser true o false para " + id);
                }
                if (!props.getBoolean("enabled")) {
                    continue;
                }
            }
            if (result.size() >= limit) {
                warning.accept("Se alcanzó el máximo de emojis cargados: " + limit);
                break;
            }
            String filename = string(props, "file", entry.getValue());
            String lower = filename.toLowerCase(Locale.ROOT);
            if (!(lower.endsWith(".png") || lower.endsWith(".gif")) || !validId(lower.substring(0, lower.length() - 4))) {
                warning.accept("Ruta de imagen inválida para " + id);
                continue;
            }
            String label = clean(string(props, "display-name", id), 48);
            String permission = string(props, "permission", "");
            if (!permission.isEmpty() && (permission.length() > 100 || !PERMISSION.matcher(permission).matches())) {
                throw new IllegalArgumentException("Permiso inválido para " + id);
            }
            int duration = integer(props, "duration", settings.duration, 1, settings.maxDuration);
            String symbol = clean(string(props, "symbol", SAMPLES.getOrDefault(id, "★")), 12);
            if (symbol.isBlank()) {
                throw new IllegalArgumentException("Símbolo vacío para " + id);
            }
            EmojiImage image = null;
            Path file = candidates.get(lower.substring(0, lower.length() - 4));
            if (file != null && file.getFileName().toString().equals(filename)) {
                try {
                    image = decoded.get(filename);
                    if (image == null && !attempted.contains(filename)) {
                        if (attempted.size() >= 256) {
                            warning.accept("Se alcanzó el límite de 256 PNG examinados por recarga.");
                            break;
                        }
                        attempted.add(filename);
                        image = EmojiImage.read(file, settings);
                        if (image.frames().length <= frameBudget) decoded.put(filename, image);
                    }
                } catch (IOException | RuntimeException ex) {
                    warning.accept("Imagen descartada (" + id + "): " + clean(ex.getMessage(), 130));
                }
            } else if (settings.maps || (props != null && props.contains("file"))) {
                warning.accept("Imagen inexistente o ambiguo para " + id);
            }
            if (image != null || (!settings.maps && (SAMPLES.containsKey(id)
                    || (props != null && props.contains("symbol"))))) {
                if (image != null) frameBudget -= image.frames().length;
                result.put(id, new Reaction(id, label, permission, duration, symbol, image));
            }
        }
        return new Catalog(settings, Collections.unmodifiableMap(result));
    }

    private static Map<String, Path> findImages(Path images, Consumer<String> warning) throws IOException {
        Map<String, Path> candidates = new TreeMap<>();
        Set<String> ambiguous = new HashSet<>();
        try (var listing = Files.newDirectoryStream(images)) {
            int scanned = 0;
            for (Path path : listing) {
                if (++scanned > MAX_DIRECTORY_ENTRIES) {
                    throw new IOException("emojis/ contiene más de " + MAX_DIRECTORY_ENTRIES + " entradas");
                }
                String name = path.getFileName().toString();
                String lower = name.toLowerCase(Locale.ROOT);
                if (!(lower.endsWith(".png") || lower.endsWith(".gif"))) {
                    continue;
                }
                String id = lower.substring(0, lower.length() - 4);
                if (!validId(id)) {
                    warning.accept("Nombre de imagen no permitido: " + clean(name, 80));
                    continue;
                }
                if (candidates.putIfAbsent(id, path) != null) {
                    ambiguous.add(id);
                }
            }
        }
        for (String id : ambiguous) {
            candidates.remove(id);
            warning.accept("Imagen duplicada por nombre: " + id);
        }
        return candidates;
    }

    private static YamlConfiguration yaml(Path path) throws Exception {
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || Files.size(path) > MAX_YAML_BYTES) {
            throw new IOException("YAML ausente o demasiado grande: " + path.getFileName());
        }
        byte[] bytes;
        try (var channel = Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             var input = Channels.newInputStream(channel)) {
            bytes = input.readNBytes((int) MAX_YAML_BYTES + 1);
        }
        if (bytes.length > MAX_YAML_BYTES) {
            throw new IOException("YAML demasiado grande: " + path.getFileName());
        }
        String content = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
            .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        var options = new org.yaml.snakeyaml.LoaderOptions();
        options.setAllowDuplicateKeys(false);
        options.setMaxAliasesForCollections(0);
        options.setNestingDepthLimit(8);
        options.setCodePointLimit((int) MAX_YAML_BYTES);
        try {
            new org.yaml.snakeyaml.Yaml(new org.yaml.snakeyaml.constructor.SafeConstructor(options))
                .load(content);
        } catch (org.yaml.snakeyaml.error.YAMLException ex) {
            throw new org.bukkit.configuration.InvalidConfigurationException(ex);
        }
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(content);
        return yaml;
    }

    static BufferedImage readPng(Path file, Settings settings) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                || Files.size(file) > settings.maxBytes) {
            throw new IOException("Archivo no regular o mayor al límite");
        }
        byte[] bytes;
        try (var channel = Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             var input = Channels.newInputStream(channel)) {
            bytes = input.readNBytes(settings.maxBytes + 1);
        }
        byte[] signature = HexFormat.of().parseHex("89504e470d0a1a0a");
        if (bytes.length < 33 || bytes.length > settings.maxBytes
                || !java.util.Arrays.equals(bytes, 0, 8, signature, 0, 8)) {
            throw new IOException("Firma PNG incorrecta o tamaño fuera del límite");
        }
        validatePngChunks(bytes);
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            var readers = ImageIO.getImageReadersByFormatName("png");
            if (!readers.hasNext()) {
                throw new IOException("No hay decodificador PNG");
            }
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || Math.max(width, height) > settings.maxDimension) {
                    throw new IOException("Dimensiones fuera del límite");
                }
                return EmojiImage.fit(reader.read(0));
            } finally {
                reader.dispose();
            }
        }
    }

    private static void validatePngChunks(byte[] bytes) throws IOException {
        var buffer = java.nio.ByteBuffer.wrap(bytes).position(8);
        var checksum = new java.util.zip.CRC32();
        boolean imageData = false;
        while (buffer.remaining() >= 12) {
            int length = buffer.getInt();
            int offset = buffer.position();
            int kind = buffer.getInt();
            if (length < 0 || length > buffer.remaining() - 4
                    || (offset == 12 && (kind != 0x49484452 || length != 13))) {
                throw new IOException("Estructura de PNG inválida");
            }
            buffer.position(buffer.position() + length);
            checksum.reset();
            checksum.update(bytes, offset, length + 4);
            if ((int) checksum.getValue() != buffer.getInt()) {
                throw new IOException("CRC PNG incorrecto");
            }
            if (kind == 0x49444154) {
                imageData = true;
            } else if (kind == 0x49454e44) {
                if (imageData && length == 0 && !buffer.hasRemaining()) {
                    return;
                }
                break;
            }
        }
        throw new IOException("PNG incompleto o con datos después de IEND");
    }

    private static String string(ConfigurationSection section, String key, String fallback) {
        if (section == null || !section.contains(key)) {
            return fallback;
        }
        if (!section.isString(key)) {
            throw new IllegalArgumentException(key + " debe ser texto");
        }
        return section.getString(key);
    }

    private static int integer(ConfigurationSection section, String key, int fallback, int min, int max) {
        if (section == null || !section.contains(key)) {
            return fallback;
        }
        if (!section.isInt(key) || section.getInt(key) < min || section.getInt(key) > max) {
            throw new IllegalArgumentException(key + " debe ser un entero entre " + min + " y " + max);
        }
        return section.getInt(key);
    }

    private static String clean(String value, int limit) {
        return value == null ? "" : value.replaceAll("[\\p{Cntrl}§]", "").codePoints()
            .limit(limit).collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append)
            .toString();
    }
}

