package platformer.ui.overlays.screens;

import platformer.engine.animation.SpriteManager;
import platformer.engine.core.GameContext;
import platformer.gameplay.inventory.Inventory;
import platformer.gameplay.inventory.craft.BlacksmithRecipeManager;
import platformer.gameplay.inventory.craft.BlacksmithRecipeManager.SmithingRecipe;
import platformer.gameplay.inventory.craft.BlacksmithRecipeManager.SwordUpgradeTier;
import platformer.gameplay.inventory.database.ItemDatabase;
import platformer.gameplay.inventory.item.InventoryItem;
import platformer.gameplay.inventory.item.ItemData;
import platformer.ui.buttons.ButtonType;
import platformer.ui.buttons.MediumButton;
import platformer.ui.buttons.SmallButton;
import platformer.ui.buttons.UIButtonRenderer;
import platformer.ui.overlays.Overlay;
import platformer.ui.overlays.controller.BlacksmithViewController;
import platformer.shared.utils.ImageUtils;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

import static platformer.shared.constants.AnimConstants.COIN_H;
import static platformer.shared.constants.AnimConstants.COIN_W;
import static platformer.shared.constants.Constants.*;
import static platformer.shared.constants.FilePaths.COIN_SHEET;
import static platformer.shared.constants.UI.*;

/**
 * Renders the Blacksmith Forge overlay where the player can temper their sword and smelt/forge equipment with category filtering and sorting.
 */
public class BlacksmithOverlay implements Overlay<MouseEvent, KeyEvent, Graphics> {

    public static final int FORGE_GRID_COLS = 5;
    public static final int FORGE_GRID_ROWS = 3;
    public static final int FORGE_SLOT_SPACING = scale(48);
    public static final int FORGE_GRID_X = scale(133);
    public static final int FORGE_GRID_Y = scale(216);

    public static final int ANVIL_CARD_X = scale(104);
    public static final int ANVIL_CARD_Y = scale(104);
    public static final int ANVIL_CARD_W = scale(290);
    public static final int ANVIL_CARD_H = scale(66);

    private final GameContext context;
    private final BlacksmithViewController controller;

    private Rectangle2D.Double overlay, anvilPanel, smithingPanel, inspectorPanel;
    private final Rectangle[] filterTabBounds = new Rectangle[4];
    private Rectangle sortButtonBounds;

    private final MediumButton[] buttons;
    private final SmallButton[] smallButtons;
    private BufferedImage coinIcon, swordIcon;

    private final Map<String, InventoryItem> renderCache = new HashMap<>();
    private final Font boldFont = new Font("Arial", Font.BOLD, FONT_MEDIUM);
    private final Font plainFont = new Font("Arial", Font.PLAIN, FONT_LIGHT);

    public BlacksmithOverlay(GameContext context) {
        this.context = context;
        this.buttons = new MediumButton[2];
        this.smallButtons = new SmallButton[2];
        initPanels();
        loadImages();
        loadButtons();
        this.controller = new BlacksmithViewController(context, this);
    }

    // Init
    private void initPanels() {
        this.overlay = new Rectangle2D.Double(PERKS_OVERLAY_X, PERKS_OVERLAY_Y, PERKS_OVERLAY_WID, PERKS_OVERLAY_HEI);
        this.anvilPanel = new Rectangle2D.Double(scale(92), scale(94), scale(314), scale(88));
        this.smithingPanel = new Rectangle2D.Double(scale(92), scale(206), scale(314), scale(162));
        this.inspectorPanel = new Rectangle2D.Double(scale(418), scale(94), scale(328), scale(274));

        int tabY = scale(189);
        int tabH = scale(14);
        int tabW = scale(46);
        int gap = scale(4);
        for (int i = 0; i < 4; i++) {
            filterTabBounds[i] = new Rectangle(scale(94) + i * (tabW + gap), tabY, tabW, tabH);
        }
        this.sortButtonBounds = new Rectangle(scale(326), tabY, scale(78), tabH);
    }

    private void loadImages() {
        this.coinIcon = SpriteManager.getInstance().loadFromSprite(COIN_SHEET, 1, 1, COIN_WID, COIN_HEI, 0, COIN_W, COIN_H)[0];
        this.swordIcon = ImageUtils.importImage("/images/objs/perks/Perk1.png", -1, -1);
    }

    private void loadButtons() {
        buttons[0] = new MediumButton(scale(475), BUY_PERK_BTN_Y, MEDIUM_BTN_WID, MEDIUM_BTN_HEI, ButtonType.CRAFT);
        buttons[1] = new MediumButton(scale(595), LEAVE_PERK_BTN_Y, MEDIUM_BTN_WID, MEDIUM_BTN_HEI, ButtonType.CLOSE);

        smallButtons[0] = new SmallButton(scale(175), scale(382), SMALL_BTN_SIZE, SMALL_BTN_SIZE, ButtonType.PREV);
        smallButtons[1] = new SmallButton(scale(298), scale(382), SMALL_BTN_SIZE, SMALL_BTN_SIZE, ButtonType.NEXT);
    }

    public Map<String, Integer> getPlayerMaterialCounts() {
        Inventory inventory = context.getPlayer().getInventory();
        Map<String, Integer> counts = new HashMap<>();
        for (InventoryItem item : inventory.getBackpack()) {
            if (item != null) counts.merge(item.getItemId(), item.getAmount(), Integer::sum);
        }
        return counts;
    }

    public boolean canAffordIngredients(Map<String, Integer> ingredients, int coinCost, Map<String, Integer> playerMats) {
        if (context.getPlayer().getCoins() < coinCost) return false;
        if (ingredients == null) return true;
        for (Map.Entry<String, Integer> entry : ingredients.entrySet()) {
            if (playerMats.getOrDefault(entry.getKey(), 0) < entry.getValue()) return false;
        }
        return true;
    }

    // Core
    @Override
    public void update() {
        Arrays.stream(buttons).forEach(MediumButton::update);
        Arrays.stream(smallButtons).forEach(SmallButton::update);
    }

    @Override
    public void render(Graphics g) {
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);

        Graphics2D g2d = (Graphics2D) g;
        Map<String, Integer> playerMats = getPlayerMaterialCounts();
        UIButtonRenderer.drawRunicPanel(g2d, overlay);
        UIButtonRenderer.drawRunicHeader(g2d, "BLACKSMITH FORGE", PERKS_OVERLAY_X + PERKS_OVERLAY_WID / 2, PERKS_TEXT_Y - scale(14));

        renderSubPanels(g2d);
        renderAnvilSection(g2d, playerMats);
        renderSmithingGrid(g2d, playerMats);
        renderForgeInspector(g2d, playerMats);
        renderButtons(g);
    }

    private void renderSubPanels(Graphics2D g2d) {
        UIButtonRenderer.drawRunicSubPanel(g2d, (int) anvilPanel.x, (int) anvilPanel.y, (int) anvilPanel.width, (int) anvilPanel.height);
        UIButtonRenderer.drawRunicSubPanel(g2d, (int) smithingPanel.x, (int) smithingPanel.y, (int) smithingPanel.width, (int) smithingPanel.height);
        UIButtonRenderer.drawRunicSubPanel(g2d, (int) inspectorPanel.x, (int) inspectorPanel.y, (int) inspectorPanel.width, (int) inspectorPanel.height);

        g2d.setFont(UIButtonRenderer.getFont(10.0f * SCALE));
        g2d.setColor(new Color(210, 228, 230));
        g2d.drawString("WEAPON TEMPERING", (int) anvilPanel.x + scale(6), (int) anvilPanel.y - scale(4));
        g2d.drawString("FORGE BLUEPRINT", (int) inspectorPanel.x + scale(6), (int) inspectorPanel.y - scale(4));

        renderFilterAndSortBar(g2d);

        for (int r = 0; r < FORGE_GRID_ROWS; r++) {
            int rowBgX = FORGE_GRID_X - scale(8);
            int rowBgY = FORGE_GRID_Y + r * FORGE_SLOT_SPACING - scale(3);
            int rowBgW = (FORGE_GRID_COLS - 1) * FORGE_SLOT_SPACING + SLOT_SIZE + scale(16);
            int rowBgH = SLOT_SIZE + scale(6);
            g2d.setColor(new Color(8, 14, 18, 115));
            g2d.fillRoundRect(rowBgX, rowBgY, rowBgW, rowBgH, scale(6), scale(6));
            g2d.setColor(new Color(55, 195, 190, 35));
            g2d.drawRoundRect(rowBgX, rowBgY, rowBgW, rowBgH, scale(6), scale(6));
        }

        g2d.setFont(UIButtonRenderer.getFont(10.0f * SCALE));
        g2d.setColor(new Color(210, 228, 230));
        int itemsPerPage = FORGE_GRID_ROWS * FORGE_GRID_COLS;
        int maxPages = Math.max(1, (int) Math.ceil((double) controller.getFilteredRecipes().size() / itemsPerPage));
        String pageText = "PAGE " + (controller.getPageIndex() + 1) + " / " + maxPages;
        FontMetrics fm = g2d.getFontMetrics();
        int centerX = (int) (smithingPanel.x + smithingPanel.width / 2);
        int pageY = scale(382) + (SMALL_BTN_SIZE + (int) (fm.getAscent() * 0.72f)) / 2;
        g2d.drawString(pageText, centerX - fm.stringWidth(pageText) / 2, pageY);
    }

    private void renderFilterAndSortBar(Graphics2D g2d) {
        Graphics2D gBar = (Graphics2D) g2d.create();
        gBar.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        gBar.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        gBar.setFont(new Font("Arial", Font.BOLD, FONT_SMALL));
        FontMetrics fm = gBar.getFontMetrics();

        BlacksmithViewController.FilterCategory[] cats = BlacksmithViewController.FilterCategory.values();
        for (int i = 0; i < cats.length; i++) {
            Rectangle r = filterTabBounds[i];
            boolean active = controller.getActiveFilter() == cats[i];
            gBar.setColor(active ? new Color(30, 85, 92, 235) : new Color(14, 24, 28, 200));
            gBar.fillRoundRect(r.x, r.y, r.width, r.height, scale(4), scale(4));
            gBar.setColor(active ? new Color(75, 245, 235, 220) : new Color(70, 95, 100, 150));
            gBar.drawRoundRect(r.x, r.y, r.width, r.height, scale(4), scale(4));

            String label = cats[i].getLabel();
            gBar.setColor(active ? new Color(185, 255, 250) : new Color(155, 175, 180));
            int tx = r.x + (r.width - fm.stringWidth(label)) / 2;
            int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
            gBar.drawString(label, tx, ty);
        }

        Rectangle sr = sortButtonBounds;
        gBar.setColor(new Color(18, 34, 40, 220));
        gBar.fillRoundRect(sr.x, sr.y, sr.width, sr.height, scale(4), scale(4));
        gBar.setColor(new Color(215, 175, 70, 180));
        gBar.drawRoundRect(sr.x, sr.y, sr.width, sr.height, scale(4), scale(4));

        String sortLabel = "SORT: " + controller.getActiveSort().getLabel();
        gBar.setColor(new Color(255, 220, 120));
        int stx = sr.x + (sr.width - fm.stringWidth(sortLabel)) / 2;
        int sty = sr.y + (sr.height + fm.getAscent() - fm.getDescent()) / 2;
        gBar.drawString(sortLabel, stx, sty);
        gBar.dispose();
    }

    private void renderAnvilSection(Graphics2D g2d, Map<String, Integer> playerMats) {
        BlacksmithRecipeManager brm = BlacksmithRecipeManager.getInstance();
        int currentTier = brm.getCurrentSwordTier(context.getWorldMemoryManager());
        List<SwordUpgradeTier> tiers = brm.getSwordUpgrades();
        SwordUpgradeTier nextTier = (currentTier < tiers.size()) ? tiers.get(currentTier) : null;

        boolean selected = controller.isAnvilSelected();
        Color cardBorder = selected ? new Color(90, 245, 240, 230) : new Color(85, 110, 115, 190);
        Color cardFill = nextTier == null ? new Color(235, 165, 30) : new Color(25, 115, 125);

        UIButtonRenderer.drawRunicSlot(g2d, ANVIL_CARD_X, ANVIL_CARD_Y, ANVIL_CARD_H, cardFill, cardBorder, false);
        if (swordIcon != null) {
            g2d.drawImage(swordIcon, ANVIL_CARD_X + scale(12), ANVIL_CARD_Y + scale(12), ANVIL_CARD_H - scale(24), ANVIL_CARD_H - scale(24), null);
        }
        if (selected) UIButtonRenderer.drawSelectedSlotFrame(g2d, ANVIL_CARD_X, ANVIL_CARD_Y, ANVIL_CARD_H);

        int textX = ANVIL_CARD_X + ANVIL_CARD_H + scale(12);
        int textY = ANVIL_CARD_Y + scale(17);

        g2d.setFont(new Font("Arial", Font.BOLD, FONT_DIALOGUE));
        g2d.setColor(new Color(255, 220, 110));
        String title = nextTier != null ? nextTier.getName() : "Runic Greatsword (MAX TIER)";
        g2d.drawString(title, textX, textY);

        int totalBonus = brm.getTotalSwordBonusDamage(context.getWorldMemoryManager());
        int currentBaseDmg = context.getPlayer().getAttackDmg();
        g2d.setFont(boldFont);
        g2d.setColor(INV_TEXT_DESC);
        String dmgLine = nextTier != null
                ? "Sword Damage: " + currentBaseDmg + "  ->  " + (currentBaseDmg + nextTier.getBonusDamage()) + " (+" + (totalBonus + nextTier.getBonusDamage()) + ")"
                : "Current Base Sword Damage: " + currentBaseDmg + " (+" + totalBonus + " Tempered)";
        g2d.drawString(dmgLine, textX, textY + scale(15));

        // Tier progress pips
        int pipX = textX;
        int pipY = textY + scale(24);
        int pipW = scale(26);
        int pipH = scale(7);
        for (int i = 0; i < tiers.size(); i++) {
            boolean unlocked = i < currentTier;
            g2d.setColor(unlocked ? new Color(255, 200, 55) : new Color(35, 50, 56));
            g2d.fillRoundRect(pipX + i * (pipW + scale(5)), pipY, pipW, pipH, scale(3), scale(3));
            g2d.setColor(unlocked ? new Color(255, 240, 150) : new Color(85, 105, 110));
            g2d.drawRoundRect(pipX + i * (pipW + scale(5)), pipY, pipW, pipH, scale(3), scale(3));
        }

        if (nextTier != null && canAffordIngredients(nextTier.getIngredients(), nextTier.getCoinCost(), playerMats)) {
            int dotS = scale(6);
            g2d.setColor(new Color(80, 250, 120));
            g2d.fillOval(ANVIL_CARD_X + scale(4), ANVIL_CARD_Y + scale(4), dotS, dotS);
        }
    }

    private void renderSmithingGrid(Graphics2D g2d, Map<String, Integer> playerMats) {
        List<SmithingRecipe> recipes = controller.getFilteredRecipes();
        int pageOffset = controller.getPageIndex() * (FORGE_GRID_ROWS * FORGE_GRID_COLS);

        for (int r = 0; r < FORGE_GRID_ROWS; r++) {
            for (int c = 0; c < FORGE_GRID_COLS; c++) {
                int slotIdx = r * FORGE_GRID_COLS + c;
                int absIdx = pageOffset + slotIdx;
                int xPos = FORGE_GRID_X + c * FORGE_SLOT_SPACING;
                int yPos = FORGE_GRID_Y + r * FORGE_SLOT_SPACING;

                SmithingRecipe recipe = absIdx < recipes.size() ? recipes.get(absIdx) : null;
                InventoryItem item = null;
                if (recipe != null) {
                    item = renderCache.computeIfAbsent(recipe.getOutput() + ":" + recipe.getAmount(), k -> new InventoryItem(recipe.getOutput(), recipe.getAmount()));
                }

                Color rFill = (item != null && item.getData() != null) ? item.getData().rarity.getColor() : null;
                Color rBorder = (item != null && item.getData() != null) ? item.getData().rarity.getTextColor() : null;
                UIButtonRenderer.drawRunicSlot(g2d, xPos, yPos, SLOT_SIZE, rFill, rBorder, false);

                if (recipe != null && item != null) {
                    boolean canForge = canAffordIngredients(recipe.getIngredients(), recipe.getCoinCost(), playerMats);
                    Composite old = g2d.getComposite();
                    if (!canForge) {
                        g2d.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.50f));
                    }
                    g2d.drawImage(item.getModel(), xPos + ITEM_OFFSET_X, yPos + ITEM_OFFSET_Y, ITEM_SIZE, ITEM_SIZE, null);
                    g2d.setComposite(old);

                    if (recipe.getAmount() > 1) UIButtonRenderer.drawStackCount(g2d, recipe.getAmount(), xPos, yPos, SLOT_SIZE);
                    if (canForge) {
                        int dotS = scale(5);
                        g2d.setColor(new Color(80, 250, 120));
                        g2d.fillOval(xPos + scale(3), yPos + scale(3), dotS, dotS);
                    }
                }
                if (!controller.isAnvilSelected() && controller.getSelectedRecipeIndex() == absIdx) {
                    UIButtonRenderer.drawSelectedSlotFrame(g2d, xPos, yPos, SLOT_SIZE);
                }
            }
        }
    }

    private void renderForgeInspector(Graphics2D g2d, Map<String, Integer> playerMats) {
        int leftX = (int) inspectorPanel.x + scale(12);
        int rightX = (int) (inspectorPanel.x + inspectorPanel.width - scale(12));
        int y = (int) inspectorPanel.y + scale(16);

        int playerCoins = context.getPlayer().getCoins();
        g2d.setFont(boldFont);
        g2d.setColor(INV_TEXT_LABEL);
        g2d.drawString("Your Gold:", leftX, y);

        String coinStr = String.valueOf(playerCoins);
        int coinW = g2d.getFontMetrics().stringWidth(coinStr);
        g2d.setColor(SHOP_TEXT_GOLD);
        g2d.drawString(coinStr, rightX - coinW - COIN_WID - scale(3), y);
        g2d.drawImage(coinIcon, rightX - COIN_WID, y - g2d.getFontMetrics().getAscent() + 1, COIN_WID, COIN_HEI, null);

        y += scale(6);
        g2d.setColor(new Color(55, 215, 210, 70));
        g2d.drawLine(leftX, y, rightX, y);
        y += scale(10);

        if (controller.isAnvilSelected()) renderSwordUpgradeDetails(g2d, leftX, rightX, y, playerCoins, playerMats);
        else renderSmithingRecipeDetails(g2d, leftX, rightX, y, playerCoins, playerMats);
    }

    private void renderSwordUpgradeDetails(Graphics2D g2d, int leftX, int rightX, int topY, int playerCoins, Map<String, Integer> playerMats) {
        BlacksmithRecipeManager brm = BlacksmithRecipeManager.getInstance();
        int currentTier = brm.getCurrentSwordTier(context.getWorldMemoryManager());
        List<SwordUpgradeTier> tiers = brm.getSwordUpgrades();

        if (currentTier >= tiers.size()) {
            g2d.setFont(new Font("Arial", Font.BOLD, FONT_DIALOGUE));
            g2d.setColor(new Color(255, 215, 80));
            g2d.drawString("Runic Blade Fully Tempered!", leftX, topY + scale(24));
            g2d.setFont(plainFont);
            g2d.setColor(INV_TEXT_DESC);
            g2d.drawString("Your weapon has reached the pinnacle of", leftX, topY + scale(44));
            g2d.drawString("the Blacksmith's art.", leftX, topY + scale(58));
            return;
        }

        SwordUpgradeTier next = tiers.get(currentTier);
        int previewS = scale(36);
        UIButtonRenderer.drawRunicSlot(g2d, leftX, topY, previewS, new Color(235, 165, 30), new Color(255, 215, 85), false);
        if (swordIcon != null) {
            g2d.drawImage(swordIcon, leftX + scale(6), topY + scale(6), previewS - scale(12), previewS - scale(12), null);
        }

        int textX = leftX + previewS + scale(10);
        g2d.setFont(boldFont);
        g2d.setColor(new Color(255, 220, 100));
        g2d.drawString(next.getName(), textX, topY + scale(13));

        boolean ready = canAffordIngredients(next.getIngredients(), next.getCoinCost(), playerMats);
        Color badgeCol = ready ? new Color(95, 245, 130) : new Color(255, 105, 105);
        UIButtonRenderer.drawBadge(g2d, ready ? "READY TO TEMPER" : "MISSING MATERIALS", textX, topY + scale(27), badgeCol, badgeCol);

        int y = topY + previewS + scale(12);
        g2d.setFont(plainFont);
        g2d.setColor(INV_TEXT_DESC);
        for (String line : wrapText(next.getDescription(), rightX - leftX, g2d.getFontMetrics())) {
            g2d.drawString(line, leftX, y);
            y += g2d.getFontMetrics().getHeight();
        }

        y += scale(6);
        renderRequirementsList(g2d, leftX, rightX, y, next.getCoinCost(), next.getIngredients(), playerCoins, playerMats);
    }

    private void renderSmithingRecipeDetails(Graphics2D g2d, int leftX, int rightX, int topY, int playerCoins, Map<String, Integer> playerMats) {
        List<SmithingRecipe> recipes = controller.getFilteredRecipes();
        int idx = controller.getSelectedRecipeIndex();
        if (idx < 0 || idx >= recipes.size()) return;

        SmithingRecipe recipe = recipes.get(idx);
        ItemData data = ItemDatabase.getInstance().getItemData(recipe.getOutput());
        if (data == null) return;

        InventoryItem preview = renderCache.computeIfAbsent(recipe.getOutput() + ":" + recipe.getAmount(),
                k -> new InventoryItem(recipe.getOutput(), recipe.getAmount()));

        int previewS = scale(36);
        UIButtonRenderer.drawRunicSlot(g2d, leftX, topY, previewS, data.rarity.getColor(), data.rarity.getTextColor(), false);
        g2d.drawImage(preview.getModel(), leftX + scale(4), topY + scale(4), previewS - scale(8), previewS - scale(8), null);

        int textX = leftX + previewS + scale(10);
        g2d.setFont(boldFont);
        g2d.setColor(data.rarity.getTextColor());
        String title = data.name + (recipe.getAmount() > 1 ? " (x" + recipe.getAmount() + ")" : "");
        g2d.drawString(title, textX, topY + scale(13));

        boolean ready = canAffordIngredients(recipe.getIngredients(), recipe.getCoinCost(), playerMats);
        Color badgeCol = ready ? new Color(95, 245, 130) : new Color(255, 105, 105);
        UIButtonRenderer.drawBadge(g2d, ready ? "READY TO FORGE" : "MISSING MATERIALS", textX, topY + scale(27), badgeCol, badgeCol);

        int y = topY + previewS + scale(12);
        g2d.setFont(plainFont);
        g2d.setColor(INV_TEXT_DESC);
        List<String> lines = wrapText(data.description, rightX - leftX, g2d.getFontMetrics());
        for (int i = 0; i < Math.min(lines.size(), 2); i++) {
            g2d.drawString(lines.get(i), leftX, y);
            y += g2d.getFontMetrics().getHeight();
        }

        y += scale(6);
        renderRequirementsList(g2d, leftX, rightX, y, recipe.getCoinCost(), recipe.getIngredients(), playerCoins, playerMats);
    }

    private void renderRequirementsList(Graphics2D g2d, int leftX, int rightX, int startY, int coinCost, Map<String, Integer> ingredients, int playerCoins, Map<String, Integer> playerMats) {
        int y = startY;
        g2d.setFont(boldFont);
        g2d.setColor(INV_TEXT_LABEL);
        g2d.drawString("Smithing Fee:", leftX, y);

        String costStr = String.valueOf(coinCost);
        int cw = g2d.getFontMetrics().stringWidth(costStr);
        g2d.setColor(playerCoins >= coinCost ? SHOP_TEXT_GOLD : SHOP_TEXT_CANNOT_AFFORD);
        g2d.drawString(costStr, rightX - cw - COIN_WID - scale(3), y);
        g2d.drawImage(coinIcon, rightX - COIN_WID, y - g2d.getFontMetrics().getAscent() + 1, COIN_WID, COIN_HEI, null);

        y += scale(6);
        g2d.setColor(new Color(55, 215, 210, 70));
        g2d.drawLine(leftX, y, rightX, y);
        y += scale(8);

        int rowH = scale(22);
        int iconBoxS = scale(18);
        for (Map.Entry<String, Integer> entry : ingredients.entrySet()) {
            String reqId = entry.getKey();
            int reqAmt = entry.getValue();
            int haveAmt = playerMats.getOrDefault(reqId, 0);

            ItemData reqData = ItemDatabase.getInstance().getItemData(reqId);
            if (reqData == null) continue;
            InventoryItem ingItem = renderCache.computeIfAbsent(reqId + ":1", k -> new InventoryItem(reqId, 1));

            UIButtonRenderer.drawRunicSlot(g2d, leftX, y, iconBoxS, reqData.rarity.getColor(), reqData.rarity.getTextColor(), false);
            g2d.drawImage(ingItem.getModel(), leftX + scale(2), y + scale(2), iconBoxS - scale(4), iconBoxS - scale(4), null);

            int rowTextY = y + scale(13);
            g2d.setFont(boldFont);
            g2d.setColor(reqData.rarity.getTextColor());
            g2d.drawString(reqData.name, leftX + iconBoxS + scale(8), rowTextY);

            String countStr = haveAmt + " / " + reqAmt;
            g2d.setColor(haveAmt >= reqAmt ? new Color(110, 255, 130) : new Color(255, 95, 95));
            int countW = g2d.getFontMetrics().stringWidth(countStr);
            g2d.drawString(countStr, rightX - countW, rowTextY);

            y += rowH;
        }

        g2d.setFont(new Font("Arial", Font.ITALIC, FONT_SMALL));
        g2d.setColor(new Color(120, 175, 180));
        g2d.drawString("Right-Click or Enter to Temper / Forge", leftX, (int) (inspectorPanel.y + inspectorPanel.height - scale(6)));
    }

    private void renderButtons(Graphics g) {
        Arrays.stream(buttons).forEach(mediumButton -> mediumButton.render(g));
        Arrays.stream(smallButtons).forEach(smallButton -> smallButton.render(g));
    }

    private List<String> wrapText(String text, int maxWidth, FontMetrics fm) {
        List<String> lines = new ArrayList<>();
        if (text == null) return lines;
        for (String paragraph : text.split("\n")) {
            String[] words = paragraph.split(" ");
            StringBuilder currentLine = new StringBuilder();
            for (String word : words) {
                if (fm.stringWidth(currentLine + " " + word) <= maxWidth) {
                    if (!currentLine.isEmpty()) currentLine.append(" ");
                    currentLine.append(word);
                }
                else {
                    lines.add(currentLine.toString());
                    currentLine = new StringBuilder(word);
                }
            }
            if (!currentLine.isEmpty()) lines.add(currentLine.toString());
        }
        return lines;
    }

    @Override
    public void mouseDragged(MouseEvent e) {}

    @Override
    public void mouseClicked(MouseEvent mouseEvent) {}

    @Override
    public void mousePressed(MouseEvent e) {
        controller.mousePressed(e);
    }

    @Override
    public void mouseReleased(MouseEvent e) {
        controller.mouseReleased(e);
    }

    @Override
    public void mouseMoved(MouseEvent e) {
        controller.mouseMoved(e);
    }

    @Override
    public void keyPressed(KeyEvent e) {
        controller.keyPressed(e);
    }

    @Override
    public void keyReleased(KeyEvent e) {
        controller.keyReleased(e);
    }

    @Override
    public void reset() {
        renderCache.clear();
    }

    public MediumButton[] getButtons() {
        return buttons;
    }

    public SmallButton[] getSmallButtons() {
        return smallButtons;
    }

    public Rectangle[] getFilterTabBounds() {
        return filterTabBounds;
    }

    public Rectangle getSortButtonBounds() {
        return sortButtonBounds;
    }
}