package com.ludorooms.shared;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The app icon in every size (packaging/icons/IconGen.java draws them), for window title bars
 * and the taskbar. Empty if the pictures can't be read: the windows still work, with Java's icon.
 */
public final class AppIcon {

    private static final int[] SIZES = {16, 24, 32, 48, 64, 128, 256};

    private AppIcon() {
    }

    // the icon at this size, scaled down smoothly from the next bigger picture; null if missing
    public static Image image(int size) {
        for (int s : SIZES) {
            if (s >= size) {
                try (InputStream in = AppIcon.class.getResourceAsStream("icons/aadukalam-" + s + ".png")) {
                    if (in == null) {
                        return null;
                    }
                    BufferedImage source = ImageIO.read(in);
                    if (s == size) {
                        return source;
                    }
                    BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
                    Graphics2D g = scaled.createGraphics();
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                    g.drawImage(source, 0, 0, size, size, null);
                    g.dispose();
                    return scaled;
                } catch (IOException e) {
                    return null;
                }
            }
        }
        return null;
    }

    public static List<Image> images() {
        List<Image> images = new ArrayList<>();
        for (int size : SIZES) {
            try (InputStream in = AppIcon.class.getResourceAsStream("icons/aadukalam-" + size + ".png")) {
                if (in != null) {
                    images.add(ImageIO.read(in));
                }
            } catch (IOException e) {
                // skip this size
            }
        }
        return images;
    }
}
