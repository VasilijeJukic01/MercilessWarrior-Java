package platformer.vfx.effects.weather;

import platformer.engine.core.GameContext;
import platformer.world.levels.Level;
import platformer.world.levels.PlacedDecoration;
import platformer.engine.physics.CollisionDetector;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static platformer.shared.constants.Constants.*;

/**
 * Structurally detects exposed terrain ceilings and overhangs in outdoor rooms and simulates
 * rain-driven water beads, falling drops with wind drift, and floor impact splashes.
 */
public class CeilingDripRenderer {

    private static final int MAX_CEILING_EMITTERS = 96;
    private static final float WETNESS_RISE_PER_TICK = 0.0009f;
    private static final float WETNESS_DECAY_PER_TICK = 0.00018f;

    private enum DripState {
        IDLE, SWELLING, FALLING, SPLASHING
    }

    private static class CeilingDrip {
        double anchorX;
        double anchorY;
        double floorY;
        double dropX;
        double dropY;
        double dropVy;
        int timer;
        int swellTicks;
        int swellDuration;
        int splashTick;
        DripState state = DripState.IDLE;
    }

    private final List<CeilingDrip> drips = new ArrayList<>();
    private final Random rand = new Random();
    private float surfaceWetness = 0.0f;
    private boolean enabledForRoom = false;

    /**
     * Scans the current room once to locate exposed overhang undersides and pre-compute their landing floors.
     */
    public void rebuildForLevel(GameContext context) {
        drips.clear();
        enabledForRoom = false;
        if (context == null || context.getLevelManager() == null) return;
        if (context.getInteriorManager() != null && context.getInteriorManager().isInterior()) return;
        if (context.getLevelManager().isInArena()) return;

        Level level = context.getLevelManager().getCurrentLevel();
        if (level == null || (level.getRoomData() != null && level.getRoomData().isInteriorRoom())) return;

        int[][] lvlData = level.getLvlData();
        int[][] fgData = level.getFgLvlData();
        if (lvlData == null || lvlData.length < 3 || lvlData[0].length < 4) return;

        enabledForRoom = true;
        int cols = lvlData.length;
        int rows = lvlData[0].length;

        for (int ty = 0; ty < rows - 3 && drips.size() < MAX_CEILING_EMITTERS; ty++) {
            int lastPlacedTx = -3;
            for (int tx = 1; tx < cols - 1 && drips.size() < MAX_CEILING_EMITTERS; tx++) {
                if (tx - lastPlacedTx < 2) continue;

                boolean ceilingHere = isCeilingTile(tx, ty, lvlData, fgData);
                if (!ceilingHere) continue;
                if (!isOpenVisibleAir(level, tx, ty + 1, lvlData, fgData)) continue;
                if (CollisionDetector.isTileSolid(tx, ty + 2, lvlData)) continue;

                int hash = Math.abs((tx * 73856093) ^ (ty * 19349663));
                if ((hash % 100) >= 46) continue;

                double anchorX = (tx + 0.18 + ((hash % 64) / 100.0)) * TILES_SIZE;
                double anchorY = (ty + 1) * TILES_SIZE;
                double floorY = CollisionDetector.getGroundY(anchorX, anchorY + 2.0, lvlData);
                double dropDist = floorY - anchorY;
                if (dropDist < TILES_SIZE * 1.6 || dropDist > TILES_SIZE * 14.0) continue;

                CeilingDrip d = new CeilingDrip();
                d.anchorX = anchorX;
                d.anchorY = anchorY;
                d.floorY = floorY;
                d.dropX = anchorX;
                d.dropY = anchorY;
                d.timer = 20 + (hash % 240);
                drips.add(d);
                lastPlacedTx = tx;
            }
        }
    }

    private boolean isCeilingTile(int tx, int ty, int[][] lvlData, int[][] fgData) {
        if (CollisionDetector.isTileSolid(tx, ty, lvlData)) return true;
        return fgData != null && fgData[tx][ty] != EMPTY_TILE;
    }

    private boolean isOpenVisibleAir(Level level, int tx, int ty, int[][] lvlData, int[][] fgData) {
        if (CollisionDetector.isTileSolid(tx, ty, lvlData)) return false;
        if (fgData != null && fgData[tx][ty] != EMPTY_TILE) return false;
        for (PlacedDecoration deco : level.getDecorationsAt(tx, ty)) {
            if (deco.getId() != null && deco.getId().equalsIgnoreCase("BLACK")) {
                return false;
            }
        }
        return true;
    }

    /**
     * Immediately synchronizes ceiling wetness when snapping weather states or loading rooms.
     */
    public void snapWetness(float rainIntensity) {
        this.surfaceWetness = Math.max(0.0f, Math.min(1.0f, rainIntensity));
        if (surfaceWetness >= 0.10f) {
            for (CeilingDrip d : drips) {
                if (d.state == DripState.IDLE && d.timer > 90) {
                    d.timer = rand.nextInt(90);
                }
            }
        }
    }

    /**
     * Advances surface wetness, bead swelling, falling drop physics, and floor splashes.
     */
    public void update(float rainIntensity, float windIntensity) {
        if (!enabledForRoom) return;

        if (rainIntensity > surfaceWetness) {
            surfaceWetness = Math.min(rainIntensity, surfaceWetness + WETNESS_RISE_PER_TICK);
        }
        else if (rainIntensity < surfaceWetness) {
            surfaceWetness = Math.max(rainIntensity, surfaceWetness - WETNESS_DECAY_PER_TICK);
        }

        boolean canSpawnNew = surfaceWetness >= 0.08f;
        double windDriftX = -Math.max(0.0f, windIntensity) * (0.28 * SCALE);

        for (int i = 0; i < drips.size(); i++) {
            CeilingDrip d = drips.get(i);
            switch (d.state) {
                case IDLE -> {
                    if (!canSpawnNew) continue;
                    if (--d.timer <= 0) {
                        d.state = DripState.SWELLING;
                        d.swellTicks = 0;
                        d.swellDuration = Math.max(18, (int) (42 - surfaceWetness * 18)) + rand.nextInt(14);
                        d.dropX = d.anchorX;
                        d.dropY = d.anchorY;
                    }
                }
                case SWELLING -> {
                    if (++d.swellTicks >= d.swellDuration) {
                        d.state = DripState.FALLING;
                        d.dropX = d.anchorX;
                        d.dropY = d.anchorY;
                        d.dropVy = 0.22 * SCALE;
                    }
                }
                case FALLING -> {
                    d.dropVy = Math.min(3.1 * SCALE, d.dropVy + 0.055 * SCALE);
                    d.dropX += windDriftX;
                    d.dropY += d.dropVy;
                    if (d.dropY >= d.floorY) {
                        d.dropY = d.floorY;
                        d.state = DripState.SPLASHING;
                        d.splashTick = 0;
                    }
                }
                case SPLASHING -> {
                    if (++d.splashTick >= 14) {
                        d.state = DripState.IDLE;
                        int baseWait = Math.max(28, (int) (260 - surfaceWetness * 200));
                        int jitter = Math.max(40, (int) (300 - surfaceWetness * 210));
                        d.timer = baseWait + rand.nextInt(jitter);
                    }
                }
            }
        }
    }

    /**
     * Renders ceiling water beads, falling rain droplets, and floor impact splashes inside the viewport.
     */
    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!enabledForRoom || drips.isEmpty()) return;

        Graphics2D g2d = (Graphics2D) g.create();
        int px = Math.max(1, (int) SCALE);

        for (int i = 0; i < drips.size(); i++) {
            CeilingDrip d = drips.get(i);
            if (d.state == DripState.IDLE) continue;

            int sx = (int) Math.round(d.dropX - xLevelOffset);
            if (sx < -24 || sx > GAME_WIDTH + 24) continue;

            if (d.state == DripState.SWELLING) {
                int sy = (int) Math.round(d.anchorY - yLevelOffset);
                if (sy < -16 || sy > GAME_HEIGHT + 16) continue;
                float p = (float) d.swellTicks / Math.max(1, d.swellDuration);
                int w = Math.max(1, Math.round((0.8f + p * 0.9f) * SCALE));
                int h = Math.max(1, Math.round((1.0f + p * 2.0f) * SCALE));
                int alpha = Math.min(220, (int) (110 + p * 105));
                g2d.setColor(new Color(175, 225, 245, alpha));
                g2d.fillRect(sx - w / 2, sy, w, h);
            }
            else if (d.state == DripState.FALLING) {
                int sy = (int) Math.round(d.dropY - yLevelOffset);
                if (sy < -16 || sy > GAME_HEIGHT + 16) continue;
                int stretch = Math.max(2, (int) Math.round((2.2 + d.dropVy / (1.4 * SCALE)) * SCALE));
                g2d.setColor(new Color(175, 228, 250, 195));
                g2d.fillRect(sx, sy - stretch, px, stretch);
                g2d.setColor(new Color(235, 250, 255, 215));
                g2d.fillRect(sx, sy - px, px, px);
            }
            else if (d.state == DripState.SPLASHING) {
                int fy = (int) Math.round(d.floorY - yLevelOffset);
                if (fy < -16 || fy > GAME_HEIGHT + 16) continue;
                float t = d.splashTick / 14.0f;
                int alpha = Math.max(0, Math.min(210, (int) ((1.0f - t) * 210)));
                int spread = (int) Math.round(d.splashTick * 0.48 * SCALE);
                int lift = (int) Math.round(Math.sin(t * Math.PI) * 3.8 * SCALE);

                g2d.setColor(new Color(185, 232, 250, alpha));
                g2d.fillRect(sx - spread, fy - lift, px, px);
                g2d.fillRect(sx + spread, fy - lift, px, px);
                if (d.splashTick < 8) {
                    int ringW = Math.max(2, (int) Math.round((2.0 + d.splashTick * 0.9) * SCALE));
                    g2d.setColor(new Color(210, 242, 255, alpha / 2));
                    g2d.fillRect(sx - ringW / 2, fy - px, ringW, px);
                }
            }
        }

        g2d.dispose();
    }

    public void reset() {
        drips.clear();
        surfaceWetness = 0.0f;
        enabledForRoom = false;
    }
}