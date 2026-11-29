import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws the Aadukalam app icon (an original design: a rounded dark board, four player-colored
 * yards in the corners, the cross-shaped track between them and a white die in the middle
 * showing five) and writes PNGs in every size plus a multi-size Windows .ico.
 *
 *   java packaging/icons/IconGen.java packaging/icons
 */
public class IconGen {

    // the game's player colors (UiTheme)
    private static final Color RED = new Color(0xE5484D);
    private static final Color GREEN = new Color(0x30A46C);
    private static final Color YELLOW = new Color(0xF5B82E);
    private static final Color BLUE = new Color(0x3E8EEA);
    private static final Color BOARD = new Color(0x0F172A);
    private static final Color TRACK = new Color(0x1E293B);
    private static final Color PIP = new Color(0x0F172A);

    static BufferedImage draw(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        float s = size;
        float pad = s * 0.04f;
        float board = s - 2 * pad;
        float r = board * 0.22f;

        // board
        g.setColor(BOARD);
        g.fill(new RoundRectangle2D.Float(pad, pad, board, board, r, r));

        // four yards: rounded squares in the corners
        float yard = board * 0.40f;
        float gap = board * 0.06f;
        float yr = yard * 0.34f;
        float a = pad + gap;
        float b = pad + board - gap - yard;
        Color[][] corners = {{RED, GREEN}, {BLUE, YELLOW}};
        for (int row = 0; row < 2; row++) {
            for (int col = 0; col < 2; col++) {
                float x = col == 0 ? a : b;
                float y = row == 0 ? a : b;
                g.setColor(corners[row][col]);
                g.fill(new RoundRectangle2D.Float(x, y, yard, yard, yr, yr));
                // a pawn hole in each yard (dropped at tiny sizes)
                if (size >= 32) {
                    float hole = yard * 0.36f;
                    g.setColor(new Color(255, 255, 255, 70));
                    g.fill(new Ellipse2D.Float(x + (yard - hole) / 2, y + (yard - hole) / 2, hole, hole));
                }
            }
        }

        // the track: a cross between the yards
        float arm = board * 0.12f;
        float c = pad + board / 2;
        g.setColor(TRACK);
        g.fill(new RoundRectangle2D.Float(c - arm / 2, pad + gap, arm, board - 2 * gap, arm, arm));
        g.fill(new RoundRectangle2D.Float(pad + gap, c - arm / 2, board - 2 * gap, arm, arm, arm));

        // home: four colored triangles meeting in the middle, under the die
        float home = board * 0.15f;
        triangle(g, RED, c, c, c - home, c - home, c + home, c - home);
        triangle(g, GREEN, c, c, c + home, c - home, c + home, c + home);
        triangle(g, YELLOW, c, c, c + home, c + home, c - home, c + home);
        triangle(g, BLUE, c, c, c - home, c + home, c - home, c - home);

        // the die, slightly turned
        float die = board * 0.30f;
        Graphics2D d = (Graphics2D) g.create();
        d.rotate(Math.toRadians(-12), c, c);
        d.setColor(new Color(0, 0, 0, 90));
        d.fill(new RoundRectangle2D.Float(c - die / 2 + die * 0.05f, c - die / 2 + die * 0.08f, die, die, die * 0.3f, die * 0.3f));
        d.setColor(Color.WHITE);
        d.fill(new RoundRectangle2D.Float(c - die / 2, c - die / 2, die, die, die * 0.3f, die * 0.3f));
        if (size >= 24) {
            float pip = die * 0.17f;
            float off = die * 0.26f;
            d.setColor(PIP);
            float[][] pips = {{0, 0}, {-off, -off}, {off, -off}, {-off, off}, {off, off}};
            for (float[] p : pips) {
                d.fill(new Ellipse2D.Float(c + p[0] - pip / 2, c + p[1] - pip / 2, pip, pip));
            }
        }
        d.dispose();
        g.dispose();
        return img;
    }

    private static void triangle(Graphics2D g, Color color, float x1, float y1, float x2, float y2, float x3, float y3) {
        Path2D.Float p = new Path2D.Float();
        p.moveTo(x1, y1);
        p.lineTo(x2, y2);
        p.lineTo(x3, y3);
        p.closePath();
        g.setColor(color);
        g.fill(p);
    }

    // .ico with PNG-compressed entries (Windows Vista and later read these)
    static void writeIco(List<BufferedImage> images, File out) throws IOException {
        List<byte[]> pngs = new ArrayList<>();
        for (BufferedImage img : images) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(img, "png", bytes);
            pngs.add(bytes.toByteArray());
        }
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(out))) {
            ByteBuffer head = ByteBuffer.allocate(6 + 16 * images.size()).order(ByteOrder.LITTLE_ENDIAN);
            head.putShort((short) 0).putShort((short) 1).putShort((short) images.size());
            int offset = 6 + 16 * images.size();
            for (int i = 0; i < images.size(); i++) {
                int w = images.get(i).getWidth();
                head.put((byte) (w >= 256 ? 0 : w)).put((byte) (w >= 256 ? 0 : w))
                        .put((byte) 0).put((byte) 0)
                        .putShort((short) 1).putShort((short) 32)
                        .putInt(pngs.get(i).length).putInt(offset);
                offset += pngs.get(i).length;
            }
            o.write(head.array());
            for (byte[] png : pngs) {
                o.write(png);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        File dir = new File(args.length > 0 ? args[0] : ".");
        int[] sizes = {16, 24, 32, 48, 64, 128, 256, 512};
        List<BufferedImage> icoImages = new ArrayList<>();
        for (int size : sizes) {
            BufferedImage img = draw(size);
            ImageIO.write(img, "png", new File(dir, "aadukalam-" + size + ".png"));
            if (size <= 256) {
                icoImages.add(img);
            }
        }
        writeIco(icoImages, new File(dir, "aadukalam.ico"));
        System.out.println("icons written to " + dir.getAbsolutePath());
    }
}
