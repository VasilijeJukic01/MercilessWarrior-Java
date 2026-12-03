package platformer.ui.overlays.hud;

import platformer.world.minimap.MinimapManager;
import platformer.ui.overlays.render.MinimapRenderer;

import java.awt.*;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.MINIMAP_ZOOM;
import static platformer.shared.constants.Constants.SCALE;

public class MinimapPanel {

    private final MinimapManager minimapManager;
    private final MinimapRenderer minimapRenderer;

    private final int x, y, width, height;
    private int offsetX = 0, offsetY = 0;

    public MinimapPanel(MinimapManager minimapManager, int x, int y, int width, int height) {
        this.minimapManager = minimapManager;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.minimapRenderer = new MinimapRenderer();
    }

    public void render(Graphics g) {
        centerOnPlayer();
        Graphics2D g2d = (Graphics2D) g;
        g2d.setColor(Color.WHITE);
        g2d.setStroke(new BasicStroke(3));
        g2d.drawRect(x, y, width, height);
        renderMinimap(g2d);
        g2d.setClip(null);
    }

    private void renderMinimap(Graphics2D g2d) {
        BufferedImage minimap = minimapManager.getMinimap();
        BufferedImage fogImage = minimapManager.getFogImage();
        g2d.setClip(x, y, width, height);

        double zoom = MINIMAP_ZOOM * (SCALE / 1.5);
        int mapWidth = (int) (minimap.getWidth() * zoom);
        int mapHeight = (int) (minimap.getHeight() * zoom);
        int mapX = x + offsetX;
        int mapY = y + offsetY;

        g2d.drawImage(minimapManager.getVisualMinimap(), mapX, mapY, mapWidth, mapHeight, null);
        if (fogImage != null) {
            g2d.drawImage(fogImage, mapX, mapY, mapWidth, mapHeight, null);
        }
        minimapRenderer.renderIcons(g2d, mapX, mapY, mapWidth, mapHeight, minimap, minimapManager);
    }

    private void centerOnPlayer() {
        Point2D.Double playerLocation = minimapManager.getPlayerLocation();
        if (playerLocation != null) {
            BufferedImage minimap = minimapManager.getMinimap();
            double zoom = MINIMAP_ZOOM * (SCALE / 1.5);
            int mapWidth = (int) (minimap.getWidth() * zoom);
            int mapHeight = (int) (minimap.getHeight() * zoom);

            offsetX = (width / 2) - (int) (playerLocation.x * zoom);
            offsetY = (height / 2) - (int) (playerLocation.y * zoom);

            offsetX = Math.max(width - mapWidth, Math.min(0, offsetX));
            offsetY = Math.max(height - mapHeight, Math.min(0, offsetY));
        }
    }
}