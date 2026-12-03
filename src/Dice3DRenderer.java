import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.util.Arrays;

/** Projects a rotating six-sided die onto the Swing board. */
final class Dice3DRenderer {
    private static final int[][] PIPS = {
        {}, {0, 0}, {-1, -1, 1, 1}, {-1, -1, 0, 0, 1, 1},
        {-1, -1, 1, -1, -1, 1, 1, 1},
        {-1, -1, 1, -1, 0, 0, -1, 1, 1, 1},
        {-1, -1, 1, -1, -1, 0, 1, 0, -1, 1, 1, 1}
    };
    // Each face stores its outward normal, horizontal axis, and vertical axis.
    private static final double[][][] FACES = {
        {{0, 0, 1}, {1, 0, 0}, {0, 1, 0}},
        {{0, -1, 0}, {1, 0, 0}, {0, 0, 1}},
        {{1, 0, 0}, {0, 0, -1}, {0, 1, 0}},
        {{-1, 0, 0}, {0, 0, 1}, {0, 1, 0}},
        {{0, 1, 0}, {1, 0, 0}, {0, 0, -1}},
        {{0, 0, -1}, {-1, 0, 0}, {0, 1, 0}}
    };

    private Dice3DRenderer() {}

    static void draw(Graphics2D g, int centerX, int centerY, int size, int result, double progress) {
        if (result < 1 || result > 6) return;
        double pitch = switch (result) {
            case 2 -> -Math.PI / 2;
            case 5 -> Math.PI / 2;
            default -> 0;
        };
        double yaw = switch (result) {
            case 3 -> -Math.PI / 2;
            case 4 -> Math.PI / 2;
            case 6 -> Math.PI;
            default -> 0;
        };
        double remaining = 1 - Math.max(0, Math.min(1, progress));
        double settle = Math.min(1, Math.max(0, (progress - 0.72) / 0.28));
        pitch += -0.5 * (1 - settle) + 4 * Math.PI * remaining * remaining;
        yaw += 0.6 * (1 - settle) + 6 * Math.PI * remaining * remaining;

        if (settle < 1) {
            g.setColor(new Color(15, 25, 40, (int) (90 * (1 - settle))));
            g.fillOval(centerX - size / 2, centerY + size / 2, size, size / 4);
        }
        Integer[] faces = {0, 1, 2, 3, 4, 5};
        final double facePitch = pitch, faceYaw = yaw;
        Arrays.sort(faces, (a, b) -> Double.compare(
            rotate(FACES[a][0], facePitch, faceYaw)[2],
            rotate(FACES[b][0], facePitch, faceYaw)[2]));
        for (int face : faces) {
            double[][] basis = FACES[face];
            double[] normal = rotate(basis[0], pitch, yaw);
            if (normal[2] <= 0) continue;
            Polygon square = new Polygon();
            for (int[] corner : new int[][] {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}}) {
                double[] point = facePoint(basis, corner[0], corner[1], 0);
                int[] pixel = project(rotate(point, pitch, yaw), centerX, centerY, size);
                square.addPoint(pixel[0], pixel[1]);
            }
            int shade = (int) (205 + 45 * normal[2]);
            g.setColor(new Color(shade, shade, Math.min(255, shade + 4)));
            g.fillPolygon(square);
            g.setColor(new Color(55, 65, 82));
            g.drawPolygon(square);
            for (int i = 0; i < PIPS[face + 1].length; i += 2) {
                double u = PIPS[face + 1][i] * 0.55;
                double v = PIPS[face + 1][i + 1] * 0.55;
                Polygon pip = new Polygon();
                for (int step = 0; step < 12; step++) {
                    double angle = step * Math.PI / 6;
                    double[] point = facePoint(basis, u + 0.16 * Math.cos(angle),
                        v + 0.16 * Math.sin(angle), 0.015);
                    int[] pixel = project(rotate(point, pitch, yaw), centerX, centerY, size);
                    pip.addPoint(pixel[0], pixel[1]);
                }
                g.setColor(new Color(30, 45, 70));
                g.fillPolygon(pip);
            }
        }
    }

    private static double[] facePoint(double[][] basis, double u, double v, double depth) {
        return new double[] {
            basis[0][0] * (1 + depth) + basis[1][0] * u + basis[2][0] * v,
            basis[0][1] * (1 + depth) + basis[1][1] * u + basis[2][1] * v,
            basis[0][2] * (1 + depth) + basis[1][2] * u + basis[2][2] * v
        };
    }

    private static double[] rotate(double[] point, double pitch, double yaw) {
        double x = point[0];
        double y = point[1] * Math.cos(pitch) - point[2] * Math.sin(pitch);
        double z = point[1] * Math.sin(pitch) + point[2] * Math.cos(pitch);
        return new double[] {x * Math.cos(yaw) + z * Math.sin(yaw), y,
            -x * Math.sin(yaw) + z * Math.cos(yaw)};
    }

    private static int[] project(double[] point, int x, int y, int size) {
        double scale = size * 0.42 * 3.5 / (3.5 - point[2]);
        return new int[] {(int) Math.round(x + point[0] * scale),
            (int) Math.round(y + point[1] * scale)};
    }
}
