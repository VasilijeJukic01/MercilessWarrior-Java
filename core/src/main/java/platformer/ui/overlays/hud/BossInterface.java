package platformer.ui.overlays.hud;

import platformer.gameplay.entities.enemies.Enemy;
import platformer.gameplay.entities.enemies.boss.Lancer;
import platformer.gameplay.entities.enemies.boss.Roric;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.image.BufferedImage;

import static platformer.shared.constants.Constants.FONT_DAMAGE;
import static platformer.shared.constants.FilePaths.LANCER_BOSS_BAR;
import static platformer.shared.constants.FilePaths.RORIC_BOSS_BAR;
import static platformer.shared.constants.UI.*;

/**
 * This class is responsible for rendering the boss HUD.
 * It is a simple image that is displayed at the top of the screen when the boss is active.
 */
public class BossInterface {

    private boolean active;
    private Enemy boss;

    private final BufferedImage[] bossBars;

    public BossInterface() {
        this.bossBars = new BufferedImage[2];
        bossBars[0] = ImageUtils.importImage(LANCER_BOSS_BAR, -1, -1);
        bossBars[1] = ImageUtils.importImage(RORIC_BOSS_BAR, -1, -1);
    }

    public void render(Graphics g) {
        if (active) {
            if (boss instanceof Lancer) {
                renderBossBar(g, bossBars[0]);
                renderBossName(g, "Lancer");
            }
            else if (boss instanceof Roric) {
                renderBossBar(g, bossBars[1]);
                renderBossName(g, "Roric");
            }
        }
    }

    private void renderBossBar(Graphics g, BufferedImage bossBar) {
        g.drawImage(bossBar, BOSS_BAR_X, BOSS_BAR_Y, BOSS_BAR_WID, BOSS_BAR_HEI, null);
    }

    private void renderBossName(Graphics g, String bossName) {
        g.setColor(Color.WHITE);
        g.setFont(new Font("Arial", Font.BOLD, FONT_DAMAGE));
        FontMetrics fm = g.getFontMetrics();
        int x = BOSS_BAR_X + (BOSS_BAR_WID - fm.stringWidth(bossName)) / 2;
        g.drawString(bossName, x, BOSS_BAR_Y);
    }

    public void reset() {
        this.active = false;
        this.boss = null;
    }

    public void injectBoss(Enemy boss) {
        this.boss = boss;
        this.active = true;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public boolean isActive() {
        return active;
    }

}
