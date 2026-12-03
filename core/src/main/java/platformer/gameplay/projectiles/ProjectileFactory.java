package platformer.gameplay.projectiles;

import platformer.gameplay.entities.Direction;
import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.enemies.boss.Lancer;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.gameplay.entities.player.Player;
import platformer.gameplay.projectiles.types.*;

import java.awt.*;

import static platformer.shared.constants.Constants.SCALE;

/**
 * A factory for creating Projectile instances.
 * This class centralizes the creation logic for all projectiles in the game, abstracting the instantiation details away from the callers.
 */
public final class ProjectileFactory {

    private static ProjectileManager manager;

    private ProjectileFactory() {}

    /**
     * Initializes the factory with the active ProjectileManager instance.
     * This MUST be called once when the game state is created.
     *
     * @param projectileManager The running ProjectileManager.
     */
    public static void init(ProjectileManager projectileManager) {
        manager = projectileManager;
    }

    private static void addProjectile(Projectile p) {
        if (manager != null && p != null) {
            manager.addProjectile(p);
        }
    }

    private static void addProjectiles(Projectile[] projectiles) {
        if (manager != null && projectiles != null) {
            manager.addProjectiles(projectiles);
        }
    }

    public static void createFireball(Player player) {
        Direction direction = (player.getFlipSign() == 1) ? Direction.LEFT : Direction.RIGHT;
        addProjectile(new Fireball((int) player.getHitBox().x, (int) player.getHitBox().y, direction));
    }

    public static void createArrow(Point position, Direction direction) {
        addProjectile(new Arrow(position.x, position.y, direction));
    }

    public static void createRoricArrow(Enemy enemy, double speedMultiplier, RoricArrow.Mode mode) {
        addProjectile(new RoricArrow((int) enemy.getHitBox().x, (int) enemy.getHitBox().y, enemy.getDirection(), speedMultiplier, mode));
    }

    public static void createRoricAngledArrow(Enemy enemy, Player player, boolean isTrap) {
        double spawnX = enemy.getHitBox().getCenterX();
        double spawnY = enemy.getHitBox().getCenterY();
        double horizontalOffset = 15 * SCALE, verticalOffset = 13 * SCALE;
        if (enemy.getDirection() == Direction.LEFT) {
            spawnX -= horizontalOffset;
            spawnY -= verticalOffset;
        }
        double angle = Math.atan2(player.getHitBox().getCenterY() - spawnY, player.getHitBox().getCenterX() - spawnX);
        addProjectile(new RoricAngledArrow((int) spawnX, (int) spawnY, angle, isTrap, enemy.getDirection()));
    }

    public static void createRoricSniperAngledArrow(Enemy enemy, double lockedAngle) {
        int spawnX = (int) enemy.getHitBox().getCenterX();
        int spawnY = (int) enemy.getHitBox().getCenterY();
        addProjectile(new RoricAngledArrow(spawnX, spawnY, lockedAngle, false, enemy.getDirection(), 1.55));
    }

    public static void createRoricGaleFan(Enemy enemy, Player player, int arrowCount, boolean centerDropsTrap) {
        double spawnX = enemy.getHitBox().getCenterX();
        double spawnY = enemy.getHitBox().getCenterY();
        if (enemy.getDirection() == Direction.LEFT) {
            spawnX -= 15 * SCALE;
            spawnY -= 13 * SCALE;
        }
        double baseAngle = Math.atan2(player.getHitBox().getCenterY() - spawnY, player.getHitBox().getCenterX() - spawnX);
        int count = Math.max(1, arrowCount);
        double spreadStep = Math.toRadians(count >= 5 ? 13.0 : 17.0);
        int centerIdx = count / 2;

        for (int i = 0; i < count; i++) {
            double offsetAngle = (i - centerIdx) * spreadStep;
            boolean dropsTrap = centerDropsTrap && (i == centerIdx);
            addProjectile(new RoricAngledArrow((int) spawnX, (int) spawnY, baseAngle + offsetAngle, dropsTrap, enemy.getDirection()));
        }
    }

    public static void createCelestialOrb(Roric roric, double angle, boolean golden, double speedMult) {
        int spawnX = (int) roric.getHitBox().getCenterX();
        int spawnY = (int) roric.getHitBox().getCenterY();
        addProjectile(new CelestialOrb(spawnX, spawnY, angle, golden, speedMult));
    }

    public static void createCelestialSkyDropOrb(int xPos, int skyY, double floorY, double dropSpeed) {
        addProjectile(CelestialOrb.createSkyDrop(xPos, skyY, floorY, dropSpeed));
    }

    public static void createCelestialGoldenSkyDropOrb(int xPos, int skyY, double floorY, double dropSpeed) {
        addProjectile(CelestialOrb.createGoldenSkyDrop(xPos, skyY, floorY, dropSpeed));
    }

    public static void createCelestialSideWallOrb(int startX, int laneY, double horizontalSpeed) {
        addProjectile(CelestialOrb.createSideWall(startX, laneY, horizontalSpeed));
    }

    public static void createCelestialDashWallOrb(int startX, int laneY, double horizontalSpeed) {
        addProjectile(CelestialOrb.createDashSideWall(startX, laneY, horizontalSpeed));
    }

    public static void createLightningBall(Lancer lancer, int shotIndex) {
        Direction dir = lancer.getDirection();
        double dirSign = (dir == Direction.LEFT) ? -1.0 : 1.0;
        int handX = (int) (lancer.getHitBox().getCenterX() + dirSign * (20 * SCALE));
        int handY = (int) (lancer.getHitBox().getCenterY() - 2 * SCALE);
        double baseAngle = (dir == Direction.LEFT) ? Math.PI : 0.0;
        double speed = 1.18 * SCALE;

        if (shotIndex == 0) {
            addProjectiles(new Projectile[]{
                    new LightningBall(handX, handY, dir, LightningBall.Mode.SPEAR_HURL_LOW),
                    new LightningBall(handX, handY, baseAngle - dirSign * Math.toRadians(22), speed, 1, false)
            });
        }
        else if (shotIndex == 1) {
            addProjectiles(new Projectile[]{
                    new LightningBall(handX, handY, baseAngle - dirSign * Math.toRadians(10), speed, 1, false),
                    new LightningBall(handX, handY, baseAngle - dirSign * Math.toRadians(26), speed, 1, false)
            });
        }
        else {
            addProjectiles(new Projectile[]{
                    new LightningBall(handX, handY, dir, LightningBall.Mode.SPEAR_HURL_LOW),
                    new LightningBall(handX, handY, baseAngle - dirSign * Math.toRadians(16), speed * 1.05, 1, false),
                    new LightningBall(handX, handY, baseAngle - dirSign * Math.toRadians(30), speed * 1.05, 1, false)
            });
        }
    }

    public static void createTrackingLightningBall(Lancer lancer) {
        int cx = (int) lancer.getHitBox().getCenterX();
        int cy = (int) lancer.getHitBox().getCenterY();
        double speed = 1.35 * SCALE;
        addProjectiles(new Projectile[]{
                new LightningBall(cx, cy, Math.toRadians(55), speed, 2, true),
                new LightningBall(cx, cy, Math.toRadians(90), speed, 2, true),
                new LightningBall(cx, cy, Math.toRadians(125), speed, 2, true)
        });
    }

    public static void createMultiLightningBallVariation1(Lancer lancer) {
        int cx = (int) lancer.getHitBox().getCenterX();
        int cy = (int) lancer.getHitBox().getCenterY();
        double speed = 1.35 * SCALE;
        double[] anglesDeg = {30, 60, 90, 120, 150};
        Projectile[] volley = new Projectile[anglesDeg.length];
        for (int i = 0; i < anglesDeg.length; i++) {
            volley[i] = new LightningBall(cx, cy, Math.toRadians(anglesDeg[i]), speed, 2, true);
        }
        addProjectiles(volley);
    }

    public static void createMultiLightningBallVariation2(Lancer lancer) {
        int cx = (int) lancer.getHitBox().getCenterX();
        int cy = (int) lancer.getHitBox().getCenterY();
        double speed = 1.35 * SCALE;
        double[] anglesDeg = {42, 74, 106, 138};
        Projectile[] volley = new Projectile[anglesDeg.length];
        for (int i = 0; i < anglesDeg.length; i++) {
            volley[i] = new LightningBall(cx, cy, Math.toRadians(anglesDeg[i]), speed, 2, true);
        }
        addProjectiles(volley);
    }

    public static void createWraithBolt(Enemy wraith) {
        int dirSign = (wraith.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (wraith.getHitBox().getCenterX() + dirSign * (18 * SCALE));
        int spawnY = (int) (wraith.getHitBox().getCenterY() - 2 * SCALE);
        addProjectile(new WraithBolt(spawnX, spawnY, wraith.getDirection()));
    }

    public static void createVoidSlash(Enemy caster) {
        int dirSign = (caster.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (caster.getHitBox().getCenterX() + dirSign * (16 * SCALE));
        int spawnY = (int) (caster.getHitBox().y + 4 * SCALE);
        addProjectile(new VoidSlashProjectile(spawnX, spawnY, caster.getDirection()));
    }

    public static void createGoblinBomb(Enemy goblin, double targetDistance) {
        int dirSign = (goblin.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (goblin.getHitBox().getCenterX() + dirSign * (10 * SCALE));
        int spawnY = (int) (goblin.getHitBox().y + 4 * SCALE);
        addProjectile(new GoblinBomb(spawnX, spawnY, goblin.getDirection(), targetDistance));
    }

    public static void createGoblinSpear(Enemy goblin) {
        int dirSign = (goblin.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (goblin.getHitBox().getCenterX() + dirSign * (14 * SCALE));
        int spawnY = (int) (goblin.getHitBox().y + 10 * SCALE);
        addProjectile(new GoblinSpear(spawnX, spawnY, goblin.getDirection()));
    }

    public static void createGoblinMageBall(Enemy goblin) {
        int dirSign = (goblin.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (goblin.getHitBox().getCenterX() + dirSign * (14 * SCALE));
        int spawnY = (int) (goblin.getHitBox().y + 8 * SCALE);
        addProjectile(new GoblinMageBall(spawnX, spawnY, goblin.getDirection()));
    }

    public static void createVenomSpit(Enemy caster) {
        int dirSign = (caster.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (caster.getHitBox().getCenterX() + dirSign * (14 * SCALE));
        int spawnY = (int) (caster.getHitBox().getCenterY() - 2 * SCALE);
        addProjectile(new VenomGlobProjectile(
                spawnX, spawnY, caster.getDirection(),
                1.65, -0.18, 0.006,
                new Color(220, 255, 175, 245),
                new Color(65, 225, 75)
        ));
    }

    public static void createThornDart(Enemy caster) {
        int dirSign = (caster.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (caster.getHitBox().getCenterX() + dirSign * (16 * SCALE));
        int spawnY = (int) (caster.getHitBox().getCenterY() - 4 * SCALE);
        addProjectile(new VenomGlobProjectile(
                spawnX, spawnY, caster.getDirection(),
                1.95, 0.0, 0.0,
                new Color(210, 255, 150, 245),
                new Color(95, 190, 50)
        ));
    }

    public static void createCyanRunicBolt(Enemy caster) {
        int dirSign = (caster.getDirection() == Direction.LEFT) ? -1 : 1;
        int spawnX = (int) (caster.getHitBox().getCenterX() + dirSign * (20 * SCALE));
        int spawnY = (int) (caster.getHitBox().getCenterY() - 4 * SCALE);
        addProjectile(new VenomGlobProjectile(
                spawnX, spawnY, caster.getDirection(),
                1.85, 0.0, 0.0,
                new Color(230, 255, 255, 245),
                new Color(0, 225, 240)
        ));
    }
}