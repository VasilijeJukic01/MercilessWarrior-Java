package platformer.gameplay.spells;

import platformer.engine.core.GameContext;
import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.spells.types.*;
import platformer.world.levels.Level;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static platformer.engine.physics.CollisionDetector.getGroundY;
import static platformer.shared.constants.Constants.*;

/**
 * Manages all active spells in the game, including their updates, telegraphs, and rendering.
 */
public class SpellManager {

    private GameContext context;

    private final List<Spell> activeSpells = new ArrayList<>();
    private final Flame flame;

    private boolean alternateLightningPattern = false;
    private boolean isTelegraphingArrowRain = false;
    private Point telegraphPosition;

    private final Random rand = new Random();

    public SpellManager() {
        this.flame = new Flame(SpellType.FLAME_1, 0, 0, FLAME_WID, FLAME_HEI);
    }

    public void wire(GameContext context) {
        this.context = context;
        initBossSpells();
    }

    // Init
    public void initBossSpells() {
        activeSpells.clear();
    }

    // Core
    public void update() {
        flame.update(context.getGameState().getPlayer());
        activeSpells.removeIf(spell -> !spell.isActive());
        List<Spell> snapshot = new ArrayList<>(activeSpells);
        for (Spell spell : snapshot) {
            spell.update(context.getGameState().getPlayer());
        }
    }

    public void render(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (flame.isActive()) flame.render(g, xLevelOffset, yLevelOffset);
        List<Spell> snapshot = new ArrayList<>(activeSpells);
        for (Spell spell : snapshot) {
            if (spell.isActive()) spell.render(g, xLevelOffset, yLevelOffset);
        }
        renderArrowRainTelegraph(g, xLevelOffset, yLevelOffset);
    }

    /**
     * Renders a pure 2D side-scroller warning column for Roric's Arrow Rain (vertical shafts, downward chevrons, and flat floor strip).
     */
    private void renderArrowRainTelegraph(Graphics g, int xLevelOffset, int yLevelOffset) {
        if (!isTelegraphingArrowRain || telegraphPosition == null) return;

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        int width = (int) (RORIC_RAIN_HB_WID * 1.15);
        int leftX = telegraphPosition.x - xLevelOffset - (width / 2);
        int rightX = leftX + width;
        double groundY = getGroundY(telegraphPosition.x, telegraphPosition.y, context.getLevelManager().getCurrentLevel().getLvlData());
        int floorScreenY = (int) Math.round(groundY - yLevelOffset + scale(4));
        int columnHeight = scale(120);
        int topY = Math.max(0, floorScreenY - columnHeight);

        float pulse = (float) (0.65 + 0.35 * Math.sin(System.currentTimeMillis() / 110.0));

        GradientPaint wash = new GradientPaint(0, topY, new Color(255, 55, 65, 0), 0, floorScreenY, new Color(255, 55, 65, (int) (75 * pulse)));
        g2d.setPaint(wash);
        g2d.fillRect(leftX, topY, width, floorScreenY - topY);
        g2d.setStroke(new BasicStroke(1.4f * SCALE));
        g2d.setColor(new Color(255, 95, 95, (int) (185 * pulse)));
        g2d.drawLine(leftX, topY + scale(25), leftX, floorScreenY);
        g2d.drawLine(rightX, topY + scale(25), rightX, floorScreenY);

        int stripH = Math.max(2, scale(3));
        g2d.setColor(new Color(255, 110, 100, (int) (220 * pulse)));
        g2d.fillRect(leftX, floorScreenY - stripH, width, stripH);

        int cx = leftX + width / 2;
        int chevW = scale(10);
        int chevH = scale(6);
        int animOffset = (int) ((System.currentTimeMillis() / 16) % scale(22));
        g2d.setStroke(new BasicStroke(1.8f * SCALE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < 3; i++) {
            int cy = topY + scale(20) + i * scale(24) + animOffset;
            if (cy >= floorScreenY - scale(10)) continue;
            g2d.setColor(new Color(255, 195, 150, (int) (180 * pulse)));
            g2d.drawLine(cx - chevW, cy - chevH, cx, cy);
            g2d.drawLine(cx + chevW, cy - chevH, cx, cy);
        }

        g2d.dispose();
    }

    // Activators
    public void spawnDashFireTrail(int centerX, int centerY, int feetY, boolean inAir, int flipSign) {
        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        if (!inAir) {
            double groundY = getGroundY(centerX, feetY - 4, lvlData);
            activeSpells.add(new DashFireTrail(centerX, (int) groundY, false, flipSign, context));
        }
        else activeSpells.add(new DashFireTrail(centerX, centerY, true, flipSign, context));
    }

    public void activateLightnings() {
        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        double[] tileColumns = alternateLightningPattern ? new double[]{4.5, 8.0, 11.5, 15.0, 18.5, 22.0} : new double[]{6.0, 9.5, 13.0, 16.5, 20.0};
        alternateLightningPattern = !alternateLightningPattern;
        for (double col : tileColumns) {
            int xPos = (int) (col * TILES_SIZE);
            double groundY = getGroundY(xPos, 6 * TILES_SIZE, lvlData);
            int yPos = (int) groundY - LIGHTNING_HEIGHT;
            Lightning bolt = new Lightning(SpellType.LIGHTNING, xPos, yPos);
            bolt.setActive(true);
            activeSpells.add(bolt);
        }
    }

    public void activateFlashes() {
        int[][] lvlData = context.getLevelManager().getCurrentLevel().getLvlData();
        Player player = context.getGameState().getPlayer();
        double playerTileX = player.getHitBox().getCenterX() / TILES_SIZE;
        double offsetTiles = 2.8 + rand.nextDouble() * 2.5;
        double leftCol = Math.max(4.5, Math.min(22.0, playerTileX - offsetTiles));
        double rightCol = Math.max(4.5, Math.min(22.0, playerTileX + offsetTiles));

        for (double col : new double[]{leftCol, rightCol}) {
            int xPos = (int) (col * TILES_SIZE);
            double groundY = getGroundY(xPos, 6 * TILES_SIZE, lvlData);
            int yPos = (int) groundY - LIGHTNING_HEIGHT;
            Lightning bolt = new Lightning(SpellType.LIGHTNING, xPos, yPos);
            bolt.setActive(true);
            activeSpells.add(bolt);
        }
    }

    public void activateRoricBeam(Roric roric) {
        Direction dir = roric.getDirection();
        activeSpells.add(new RoricBeam(SpellType.RORIC_BEAM, (int) roric.getHitBox().x, (int) roric.getHitBox().y, dir, false));
    }

    public void activateSweepingRoricBeam() {
        Level level = context.getLevelManager().getCurrentLevel();
        double arenaW = level.getLevelTilesWidth() * TILES_SIZE;
        double groundY = resolveArenaGroundY((int) (arenaW * 0.5), level) + scale(6);

        double leftOrbX = 2.6 * TILES_SIZE;
        double rightOrbX = (level.getLevelTilesWidth() - 2.6) * TILES_SIZE;
        double orbY = Math.max(2.4 * TILES_SIZE, groundY - (8.0 * TILES_SIZE));

        double dy = groundY - orbY;
        double centerX = arenaW * 0.5;

        boolean outwardSplit = rand.nextBoolean();
        if (outwardSplit) {
            double leftStartAng = Math.atan2(dy, (centerX - 1.0 * TILES_SIZE) - leftOrbX);
            double leftEndAng = Math.atan2(dy, (2.6 * TILES_SIZE) - leftOrbX);
            double rightStartAng = Math.atan2(dy, (centerX + 1.0 * TILES_SIZE) - rightOrbX);
            double rightEndAng = Math.atan2(dy, ((level.getLevelTilesWidth() - 2.6) * TILES_SIZE) - rightOrbX);
            activeSpells.add(new RoricBeam(leftOrbX, orbY, leftStartAng, leftEndAng, groundY, Direction.LEFT));
            activeSpells.add(new RoricBeam(rightOrbX, orbY, rightStartAng, rightEndAng, groundY, Direction.RIGHT));
        }
        else {
            double leftStartAng = Math.atan2(dy, (3.0 * TILES_SIZE) - leftOrbX);
            double leftEndAng = Math.atan2(dy, (centerX - 2.2 * TILES_SIZE) - leftOrbX);
            double rightStartAng = Math.atan2(dy, ((level.getLevelTilesWidth() - 3.0) * TILES_SIZE) - rightOrbX);
            double rightEndAng = Math.atan2(dy, (centerX + 2.2 * TILES_SIZE) - rightOrbX);
            activeSpells.add(new RoricBeam(leftOrbX, orbY, leftStartAng, leftEndAng, groundY, Direction.RIGHT));
            activeSpells.add(new RoricBeam(rightOrbX, orbY, rightStartAng, rightEndAng, groundY, Direction.LEFT));
        }
    }

    public void activateArrowRain() {
        if (telegraphPosition == null) return;
        int xPos = telegraphPosition.x;
        double groundY = getGroundY(telegraphPosition.x, telegraphPosition.y, context.getLevelManager().getCurrentLevel().getLvlData());
        int yPos = (int) (groundY - (405 * SCALE));
        activeSpells.add(new ArrowRain(SpellType.ARROW_RAIN, xPos, yPos));
    }

    public void spawnSkyBeam() {
        Level currentLevel = context.getLevelManager().getCurrentLevel();
        int levelWidthInTiles = currentLevel.getLevelTilesWidth();
        int minPixelX = 2 * TILES_SIZE;
        int maxPixelX = Math.max(minPixelX + TILES_SIZE, (levelWidthInTiles - 3) * TILES_SIZE);
        int xPos = minPixelX + rand.nextInt(maxPixelX - minPixelX);
        double groundY = resolveArenaGroundY(xPos, currentLevel);
        activeSpells.add(new RoricSkyBeam(SpellType.RORIC_SKY_BEAM, xPos, 0, false, groundY));
    }

    public void spawnSkyBeamAt(int xPos) {
        Level currentLevel = context.getLevelManager().getCurrentLevel();
        int xOffset = (int) (24 * SCALE);
        double groundY = resolveArenaGroundY(xPos, currentLevel);
        activeSpells.add(new RoricSkyBeam(SpellType.RORIC_SKY_BEAM, xPos - xOffset, 0, true, groundY));
    }

    private double resolveArenaGroundY(int worldX, Level level) {
        int clampedX = Math.max(TILES_SIZE * 2, Math.min((level.getLevelTilesWidth() - 2) * TILES_SIZE, worldX));
        double startY = (context.getPlayer() != null) ? Math.min(context.getPlayer().getHitBox().y, 6.0 * TILES_SIZE) : (5.0 * TILES_SIZE);
        return getGroundY(clampedX, Math.max(2.0 * TILES_SIZE, startY), level.getLvlData());
    }

    public void startArrowRainTelegraph(Player player) {
        this.isTelegraphingArrowRain = true;
        this.telegraphPosition = new Point((int) player.getHitBox().getCenterX(), (int) player.getHitBox().getCenterY());
    }

    public void stopArrowRainTelegraph() {
        this.isTelegraphingArrowRain = false;
    }

    public void reset() {
        activeSpells.clear();
        isTelegraphingArrowRain = false;
    }

    public Flame getFlames() {
        return flame;
    }
}