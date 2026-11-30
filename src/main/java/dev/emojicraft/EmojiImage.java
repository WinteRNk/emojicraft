package dev.emojicraft;

import java.awt.AlphaComposite;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.channels.Channels;
import java.nio.file.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import org.w3c.dom.Node;

record EmojiImage(BufferedImage[] frames, long[] ends) {
    static final int MAX_FRAMES = 60;

    static EmojiImage read(Path file, Catalog.Settings settings) throws IOException {
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".gif")) {
            return new EmojiImage(new BufferedImage[]{Catalog.readPng(file, settings)}, new long[]{100});
        }
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > settings.maxBytes()) {
            throw new IOException("GIF fuera del límite de bytes o archivo no regular");
        }
        byte[] bytes;
        try (var channel = Files.newByteChannel(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
             var input = Channels.newInputStream(channel)) {
            bytes = input.readNBytes(settings.maxBytes() + 1);
        }
        if (bytes.length < 14 || bytes.length > settings.maxBytes() || bytes[bytes.length - 1] != 0x3b
                || !(new String(bytes, 0, 6, java.nio.charset.StandardCharsets.US_ASCII).matches("GIF8[79]a"))) {
            throw new IOException("GIF inválido");
        }
        var reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(stream, false, false);
            var screen = child(reader.getStreamMetadata().getAsTree("javax_imageio_gif_stream_1.0"),
                "LogicalScreenDescriptor");
            int w = number(screen, "logicalScreenWidth"), h = number(screen, "logicalScreenHeight");
            if (w < 1 || h < 1 || w > settings.maxDimension() || h > settings.maxDimension()) throw new IOException("Dimensiones GIF fuera del límite");
            var frames = new ArrayList<BufferedImage>();
            long[] timing = new long[MAX_FRAMES];
            long total = 0;
            var canvas = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i <= MAX_FRAMES; i++) {
                Node metadata;
                try {
                    metadata = reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                } catch (IndexOutOfBoundsException end) {
                    break;
                }
                if (i == MAX_FRAMES) throw new IOException("GIF superior a 60 fotogramas");
                Node descriptor = child(metadata, "ImageDescriptor");
                int x = number(descriptor, "imageLeftPosition"), y = number(descriptor, "imageTopPosition");
                int fw = number(descriptor, "imageWidth"), fh = number(descriptor, "imageHeight");
                if (x < 0 || y < 0 || fw < 1 || fh < 1 || x + fw > w || y + fh > h) {
                    throw new IOException("Fotograma fuera del lienzo GIF");
                }
                Node control = child(metadata, "GraphicControlExtension");
                String disposal = control == null ? "" : attr(control, "disposalMethod");
                var previous = disposal.equals("restoreToPrevious") ? copy(canvas) : null;
                var g = canvas.createGraphics();
                try {
                    g.drawImage(reader.read(i), x, y, null);
                    frames.add(fit(canvas));
                    if (disposal.equals("restoreToBackgroundColor")) {
                        g.setComposite(AlphaComposite.Clear);
                        g.fillRect(x, y, fw, fh);
                    }
                } finally {
                    g.dispose();
                }
                if (previous != null) canvas = previous;
                total += control == null ? 125 : Math.max(125, number(control, "delayTime") * 10L);
                timing[i] = total;
            }
            if (frames.isEmpty()) throw new IOException("GIF sin fotogramas");
            return new EmojiImage(frames.toArray(BufferedImage[]::new), Arrays.copyOf(timing, frames.size()));
        } finally {
            reader.dispose();
        }
    }

    private static BufferedImage copy(BufferedImage source) {
        var target = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        target.setData(source.getRaster());
        return target;
    }

    static BufferedImage fit(BufferedImage source) {
        var target = new BufferedImage(Catalog.MAP_SIZE, Catalog.MAP_SIZE, BufferedImage.TYPE_INT_ARGB);
        double scale = 112.0 / Math.max(source.getWidth(), source.getHeight());
        int w = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(source.getHeight() * scale));
        var g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, (Catalog.MAP_SIZE - w) / 2, (Catalog.MAP_SIZE - h) / 2, w, h, null);
        } finally {
            g.dispose();
        }
        return target;
    }

    private static Node child(Node parent, String name) {
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node.getNodeName().equals(name)) return node;
        }
        return null;
    }

    private static String attr(Node node, String name) {
        return node.getAttributes().getNamedItem(name).getNodeValue();
    }

    private static int number(Node node, String name) {
        return Integer.parseInt(attr(node, name));
    }
}



