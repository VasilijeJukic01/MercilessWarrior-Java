package platformer.ui.overlays.screens;

import platformer.engine.animation.SpriteManager;
import platformer.engine.core.GameContext;
import platformer.gameplay.inventory.database.ItemDatabase;
import platformer.gameplay.inventory.item.InventoryItem;
import platformer.gameplay.inventory.item.ItemData;
import platformer.ui.buttons.ButtonType;
import platformer.ui.buttons.MediumButton;
import platformer.ui.buttons.SmallButton;
import platformer.ui.buttons.UIButtonRenderer;
import platformer.ui.components.slots.QuestSlot;
import platformer.ui.overlays.Overlay;
import platformer.ui.overlays.controller.QuestViewController;
import platformer.world.quests.Quest;
import platformer.world.quests.QuestManager;
import platformer.world.quests.QuestObjective;
import platformer.world.quests.QuestObjectiveType;
import platformer.world.quests.QuestType;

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
import static platformer.shared.constants.FilePaths.QUEST_EXP_PATH;
import static platformer.shared.constants.UI.*;

/**
 * Renders the upgraded Runic Quest Log overlay with category filtering, progress tracking, multi-step objective breakdown, and cached runic reward plaques.
 */
public class QuestOverlay implements Overlay<MouseEvent, KeyEvent, Graphics> {

    private static final Color DIVIDER_COLOR = new Color(55, 215, 210, 70);
    private static final Color SECTION_LABEL_COLOR = new Color(210, 228, 230);
    private static final Color SUB_HEADER_COLOR = new Color(165, 210, 212);
    private static final Color PROGRESSIVE_COLOR = new Color(235, 185, 75);
    private static final Color REPEATABLE_COLOR = new Color(65, 225, 220);
    private static final Color COMPLETED_COLOR = new Color(95, 235, 145);
    private static final Color ACTIVE_CYAN = new Color(80, 240, 235);
    private static final Color MUTED_TEXT = new Color(130, 150, 155);

    private final QuestManager questManager;
    private final QuestViewController controller;
    private final MediumButton[] mediumButtons;
    private final SmallButton[] smallButtons;

    private Rectangle2D.Double overlay, questListPanel, inspectorPanel;
    private final Rectangle[] filterTabBounds = new Rectangle[4];
    private BufferedImage coinIcon, expIcon;

    private final Map<String, InventoryItem> itemRewardCache = new HashMap<>();

    private final Font tabFont = new Font("Arial", Font.BOLD, FONT_SMALL);
    private final Font detailTitleFont = new Font("Arial", Font.BOLD, FONT_DIALOGUE);
    private final Font sectionFont = new Font("Arial", Font.BOLD, FONT_MEDIUM);
    private final Font bodyFont = new Font("Arial", Font.PLAIN, FONT_LIGHT);
    private final Font boldSmallFont = new Font("Arial", Font.BOLD, FONT_LIGHT);
    private final Font hintFont = new Font("Arial", Font.ITALIC, FONT_SMALL);

    public QuestOverlay(GameContext context) {
        this.questManager = context.getQuestManager();
        this.controller = new QuestViewController(context, this);
        this.smallButtons = new SmallButton[2];
        this.mediumButtons = new MediumButton[1];
        init();
    }

    private void init() {
        initPanels();
        loadImages();
        loadButtons();
    }

    private void initPanels() {
        this.overlay = new Rectangle2D.Double(PERKS_OVERLAY_X, PERKS_OVERLAY_Y, PERKS_OVERLAY_WID, PERKS_OVERLAY_HEI);
        this.questListPanel = new Rectangle2D.Double(scale(89), scale(112), scale(304), scale(256));
        this.inspectorPanel = new Rectangle2D.Double(scale(405), scale(112), scale(336), scale(256));

        int tabY = scale(92);
        int tabH = scale(16);
        int tabW = scale(73);
        int gap = scale(4);
        for (int i = 0; i < filterTabBounds.length; i++) {
            filterTabBounds[i] = new Rectangle(scale(89) + i * (tabW + gap), tabY, tabW, tabH);
        }
    }

    private void loadImages() {
        this.coinIcon = SpriteManager.getInstance().getCoinAnimations()[1][0];
        this.expIcon = SpriteManager.getInstance().loadFromSprite(QUEST_EXP_PATH, 1, 0, QUEST_ICON_SIZE, QUEST_ICON_SIZE, 0, COIN_W, COIN_H)[0];
    }

    private void loadButtons() {
        int listCenterX = (int) (questListPanel.x + questListPanel.width / 2);
        int pageBtnY = scale(382);
        smallButtons[0] = new SmallButton(listCenterX - scale(68) - SMALL_BTN_SIZE, pageBtnY, SMALL_BTN_SIZE, SMALL_BTN_SIZE, ButtonType.PREV);
        smallButtons[1] = new SmallButton(listCenterX + scale(68), pageBtnY, SMALL_BTN_SIZE, SMALL_BTN_SIZE, ButtonType.NEXT);

        int closeX = (int) (inspectorPanel.x + (inspectorPanel.width - MEDIUM_BTN_WID) / 2);
        mediumButtons[0] = new MediumButton(closeX, LEAVE_PERK_BTN_Y, MEDIUM_BTN_WID, MEDIUM_BTN_HEI, ButtonType.CLOSE);
    }

    @Override
    public void update() {
        Arrays.stream(smallButtons).forEach(SmallButton::update);
        Arrays.stream(mediumButtons).forEach(MediumButton::update);
        controller.update();
    }

    @Override
    public void render(Graphics g) {
        g.setColor(new Color(0, 0, 0, 170));
        g.fillRect(0, 0, GAME_WIDTH, GAME_HEIGHT);

        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        UIButtonRenderer.drawRunicPanel(g2d, overlay);
        UIButtonRenderer.drawRunicHeader(g2d, "QUEST LOG", PERKS_OVERLAY_X + PERKS_OVERLAY_WID / 2, PERKS_TEXT_Y - scale(14));

        List<QuestSlot> filteredSlots = controller.getFilteredSlots();
        renderFilterTabs(g2d);
        renderSubPanels(g2d, filteredSlots);
        renderQuestSlots(g2d, filteredSlots);
        renderQuestDetails(g2d, filteredSlots);
        renderButtons(g2d);

        g2d.dispose();
    }

    private void renderFilterTabs(Graphics2D g2d) {
        g2d.setFont(tabFont);
        FontMetrics fm = g2d.getFontMetrics();
        QuestViewController.FilterTab[] tabs = QuestViewController.FilterTab.values();

        for (int i = 0; i < tabs.length; i++) {
            Rectangle r = filterTabBounds[i];
            boolean active = controller.getActiveFilter() == tabs[i];
            boolean hovered = controller.getHoveredFilterIndex() == i;

            Color bg = active ? new Color(28, 84, 92, 240) : (hovered ? new Color(22, 46, 54, 225) : new Color(14, 24, 28, 205));
            Color border = active ? new Color(75, 245, 235, 225) : (hovered ? new Color(95, 195, 195, 190) : new Color(70, 95, 100, 155));

            g2d.setColor(bg);
            g2d.fillRoundRect(r.x, r.y, r.width, r.height, scale(4), scale(4));
            g2d.setColor(border);
            g2d.setStroke(new BasicStroke(1.1f));
            g2d.drawRoundRect(r.x, r.y, r.width, r.height, scale(4), scale(4));

            String label = tabs[i].getLabel();
            g2d.setColor(active ? new Color(190, 255, 250) : (hovered ? Color.WHITE : new Color(155, 175, 180)));
            int tx = r.x + (r.width - fm.stringWidth(label)) / 2;
            int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
            g2d.drawString(label, tx, ty);
        }
    }

    private void renderSubPanels(Graphics2D g2d, List<QuestSlot> filteredSlots) {
        UIButtonRenderer.drawRunicSubPanel(g2d, (int) questListPanel.x, (int) questListPanel.y, (int) questListPanel.width, (int) questListPanel.height);
        UIButtonRenderer.drawRunicSubPanel(g2d, (int) inspectorPanel.x, (int) inspectorPanel.y, (int) inspectorPanel.width, (int) inspectorPanel.height);

        g2d.setFont(UIButtonRenderer.getFont(10.0f * SCALE));
        g2d.setColor(SECTION_LABEL_COLOR);
        g2d.drawString("QUEST DETAILS", (int) inspectorPanel.x + scale(4), (int) inspectorPanel.y - scale(5));

        int activeCount = 0;
        int doneCount = 0;
        for (QuestSlot slot : questManager.getSlots()) {
            if (slot.getQuest() == null) continue;
            if (slot.getQuest().isCompleted()) doneCount++;
            else activeCount++;
        }

        String summary = activeCount + " ACTIVE  |  " + doneCount + " DONE";
        g2d.setFont(tabFont);
        g2d.setColor(SUB_HEADER_COLOR);
        int summaryW = g2d.getFontMetrics().stringWidth(summary);
        g2d.drawString(summary, (int) (inspectorPanel.x + inspectorPanel.width - summaryW - scale(4)), (int) inspectorPanel.y - scale(6));

        int maxPages = Math.max(1, (int) Math.ceil((double) filteredSlots.size() / QUEST_SLOT_CAP));
        String pageText = "PAGE " + (controller.getCurrentPage() + 1) + " / " + maxPages;
        g2d.setFont(UIButtonRenderer.getFont(10.0f * SCALE));
        g2d.setColor(SECTION_LABEL_COLOR);
        FontMetrics fmPage = g2d.getFontMetrics();
        int listCenterX = (int) (questListPanel.x + questListPanel.width / 2);
        int pageY = scale(382) + (SMALL_BTN_SIZE + (int) (fmPage.getAscent() * 0.72f)) / 2;
        g2d.drawString(pageText, listCenterX - fmPage.stringWidth(pageText) / 2, pageY);
    }

    private void renderQuestSlots(Graphics2D g2d, List<QuestSlot> filteredSlots) {
        if (filteredSlots.isEmpty()) {
            g2d.setFont(hintFont);
            g2d.setColor(MUTED_TEXT);
            String emptyMsg = switch (controller.getActiveFilter()) {
                case COMPLETED -> "No completed quests yet.";
                case REPEATABLE -> "No repeatable contracts active.";
                case ACTIVE -> "No active quests remaining.";
                case ALL -> "Your quest log is empty.";
            };
            FontMetrics fm = g2d.getFontMetrics();
            int tx = (int) (questListPanel.x + (questListPanel.width - fm.stringWidth(emptyMsg)) / 2);
            int ty = (int) (questListPanel.y + questListPanel.height / 2);
            g2d.drawString(emptyMsg, tx, ty);
            return;
        }

        int cardX = (int) questListPanel.x + scale(10);
        int cardW = (int) questListPanel.width - scale(20);
        int cardH = scale(54);
        int cardStride = scale(60);
        int startY = (int) questListPanel.y + scale(11);

        int start = controller.getCurrentPage() * QUEST_SLOT_CAP;
        int end = Math.min(start + QUEST_SLOT_CAP, filteredSlots.size());

        for (int i = start; i < end; i++) {
            QuestSlot slot = filteredSlots.get(i);
            slot.setBounds(cardX, startY + (i - start) * cardStride, cardW, cardH);
            slot.setSelected(i == controller.getSelectedQuest());
            slot.setHovered(i == controller.getHoveredSlotIndex());
            slot.render(g2d);
        }
    }

    private void renderQuestDetails(Graphics2D g2d, List<QuestSlot> filteredSlots) {
        int leftX = (int) inspectorPanel.x + scale(12);
        int rightX = (int) (inspectorPanel.x + inspectorPanel.width - scale(12));
        int contentW = rightX - leftX;

        if (filteredSlots.isEmpty() || controller.getSelectedQuest() >= filteredSlots.size()) {
            g2d.setFont(hintFont);
            g2d.setColor(MUTED_TEXT);
            String prompt = "Select a quest from the list to inspect objectives and rewards.";
            FontMetrics fm = g2d.getFontMetrics();
            int tx = (int) (inspectorPanel.x + (inspectorPanel.width - fm.stringWidth(prompt)) / 2);
            int ty = (int) (inspectorPanel.y + inspectorPanel.height / 2);
            g2d.drawString(prompt, tx, ty);
            return;
        }

        Quest quest = filteredSlots.get(controller.getSelectedQuest()).getQuest();
        if (quest == null) return;

        int rewardsTrayTop = (int) (inspectorPanel.y + inspectorPanel.height - scale(64));
        int y = (int) inspectorPanel.y + scale(20);

        y = renderInspectorHeader(g2d, quest, leftX, rightX, contentW, y);
        y = renderInspectorDescription(g2d, quest, leftX, contentW, y);
        renderInspectorObjectives(g2d, quest, leftX, rightX, contentW, y, rewardsTrayTop - scale(6));
        renderInspectorRewards(g2d, quest, leftX, rightX, rewardsTrayTop);
    }

    private int renderInspectorHeader(Graphics2D g2d, Quest quest, int leftX, int rightX, int contentW, int y) {
        g2d.setFont(detailTitleFont);
        g2d.setColor(Color.WHITE);
        List<String> titleLines = wrapText(quest.getName(), contentW, g2d.getFontMetrics());
        if (!titleLines.isEmpty()) {
            g2d.drawString(titleLines.get(0), leftX, y);
        }

        int badgeY = y + scale(15);
        int bx = leftX;

        Color typeColor = quest.getType() == QuestType.REPEATABLE ? REPEATABLE_COLOR : PROGRESSIVE_COLOR;
        String typeLabel = quest.getType() == QuestType.REPEATABLE ? "REPEATABLE" : "QUEST";
        UIButtonRenderer.drawBadge(g2d, typeLabel, bx, badgeY, typeColor, typeColor);
        bx += measureBadgeWidth(g2d, typeLabel) + scale(5);

        Color statusColor = quest.isCompleted() ? COMPLETED_COLOR : ACTIVE_CYAN;
        String statusLabel = quest.isCompleted() ? "COMPLETED" : "IN PROGRESS";
        UIButtonRenderer.drawBadge(g2d, statusLabel, bx, badgeY, statusColor, statusColor);
        bx += measureBadgeWidth(g2d, statusLabel) + scale(5);

        if (quest.getLevelRequirement() > 0) {
            String lvlLabel = "LVL " + quest.getLevelRequirement();
            Color lvlColor = new Color(255, 200, 90);
            UIButtonRenderer.drawBadge(g2d, lvlLabel, bx, badgeY, lvlColor, lvlColor);
            bx += measureBadgeWidth(g2d, lvlLabel) + scale(5);
        }

        if (quest.getFollower() != null) {
            String allyLabel = "ALLY: " + quest.getFollower().name().replace('_', ' ');
            Color allyColor = new Color(185, 165, 255);
            if (bx + measureBadgeWidth(g2d, allyLabel) <= rightX) {
                UIButtonRenderer.drawBadge(g2d, allyLabel, bx, badgeY, allyColor, allyColor);
            }
        }

        int dividerY = badgeY + scale(7);
        g2d.setColor(DIVIDER_COLOR);
        g2d.setStroke(new BasicStroke(1.0f));
        g2d.drawLine(leftX, dividerY, rightX, dividerY);

        return dividerY + scale(13);
    }

    private int renderInspectorDescription(Graphics2D g2d, Quest quest, int leftX, int contentW, int y) {
        g2d.setFont(bodyFont);
        g2d.setColor(INV_TEXT_DESC);
        FontMetrics fm = g2d.getFontMetrics();
        List<String> lines = wrapText(quest.getDescription(), contentW, fm);
        int maxLines = Math.min(lines.size(), 3);
        for (int i = 0; i < maxLines; i++) {
            g2d.drawString(lines.get(i), leftX, y);
            y += fm.getHeight();
        }
        return y + scale(5);
    }

    private void renderInspectorObjectives(Graphics2D g2d, Quest quest, int leftX, int rightX, int contentW, int startY, int maxY) {
        int y = startY;
        g2d.setFont(sectionFont);
        g2d.setColor(SECTION_LABEL_COLOR);
        g2d.drawString("OBJECTIVES", leftX, y);

        List<QuestObjective> objectives = quest.getObjectives();
        int totalSteps = objectives != null ? objectives.size() : 0;
        if (totalSteps > 0) {
            int completedSteps = quest.isCompleted() ? totalSteps : Math.min(quest.getActiveObjectiveIndex(), totalSteps);
            String stepCounter = quest.isCompleted() ? "ALL COMPLETE" : "STEP " + Math.min(completedSteps + 1, totalSteps) + " / " + totalSteps;
            g2d.setFont(tabFont);
            g2d.setColor(quest.isCompleted() ? COMPLETED_COLOR : SUB_HEADER_COLOR);
            int sw = g2d.getFontMetrics().stringWidth(stepCounter);
            g2d.drawString(stepCounter, rightX - sw, y);
        }

        y += scale(4);
        g2d.setColor(DIVIDER_COLOR);
        g2d.drawLine(leftX, y, rightX, y);
        y += scale(13);

        if (objectives == null || objectives.isEmpty()) return;

        int markerX = leftX + scale(3);
        int textX = leftX + scale(12);
        int textMaxW = rightX - textX;

        for (int i = 0; i < objectives.size(); i++) {
            if (y > maxY) break;

            QuestObjective objective = objectives.get(i);
            boolean isComplete = quest.isCompleted() || objective.getCurrentAmount() >= objective.getRequiredAmount();
            boolean isActive = !quest.isCompleted() && (i == quest.getActiveObjectiveIndex());
            boolean showCounter = !objective.isHideCounter() && !(objective.getType() == QuestObjectiveType.INTERACT && objective.getRequiredAmount() <= 1);

            Color markerColor = isComplete ? COMPLETED_COLOR : (isActive ? ACTIVE_CYAN : new Color(95, 115, 120));
            drawObjectiveMarker(g2d, markerX, y - scale(3), markerColor, isComplete || isActive);

            String countStr = showCounter ? (objective.getCurrentAmount() + " / " + objective.getRequiredAmount()) : "";
            int reservedRight = 0;
            if (!countStr.isEmpty()) {
                g2d.setFont(boldSmallFont);
                reservedRight = g2d.getFontMetrics().stringWidth(countStr) + scale(8);
                g2d.setColor(isComplete ? COMPLETED_COLOR : (isActive ? ACTIVE_CYAN : MUTED_TEXT));
                g2d.drawString(countStr, rightX - g2d.getFontMetrics().stringWidth(countStr), y);
            }

            g2d.setFont(isActive ? boldSmallFont : bodyFont);
            g2d.setColor(isComplete ? COMPLETED_COLOR : (isActive ? Color.WHITE : MUTED_TEXT));
            FontMetrics fmObj = g2d.getFontMetrics();
            List<String> wrapped = wrapText(objective.getDescription(), textMaxW - reservedRight, fmObj);
            int linesDrawn = Math.min(wrapped.size(), 2);
            for (int l = 0; l < linesDrawn; l++) {
                if (y > maxY) break;
                g2d.drawString(wrapped.get(l), textX, y);
                if (l < linesDrawn - 1) y += fmObj.getHeight();
            }

            if (isActive && showCounter && objective.getRequiredAmount() > 1 && y + scale(9) <= maxY) {
                int barY = y + scale(4);
                int barW = rightX - textX;
                int barH = scale(4);
                double ratio = Math.min(1.0, (double) objective.getCurrentAmount() / Math.max(1, objective.getRequiredAmount()));

                g2d.setColor(new Color(8, 14, 18, 225));
                g2d.fillRoundRect(textX, barY, barW, barH, scale(2), scale(2));
                int fillW = (int) Math.round(barW * ratio);
                if (fillW > 0) {
                    g2d.setColor(ACTIVE_CYAN);
                    g2d.fillRoundRect(textX, barY, Math.max(scale(2), fillW), barH, scale(2), scale(2));
                }
                y += scale(9);
            }

            y += fmObj.getHeight() + scale(2);
        }
    }

    private void drawObjectiveMarker(Graphics2D g2d, int cx, int cy, Color color, boolean filled) {
        int r = scale(2.5);
        Polygon diamond = new Polygon(
                new int[]{cx, cx + r, cx, cx - r},
                new int[]{cy - r, cy, cy + r, cy},
                4
        );
        g2d.setColor(color);
        if (filled) g2d.fillPolygon(diamond);
        else g2d.drawPolygon(diamond);
    }

    private void renderInspectorRewards(Graphics2D g2d, Quest quest, int leftX, int rightX, int trayTop) {
        int y = trayTop;
        g2d.setColor(DIVIDER_COLOR);
        g2d.setStroke(new BasicStroke(1.0f));
        g2d.drawLine(leftX, y, rightX, y);

        y += scale(13);
        g2d.setFont(sectionFont);
        g2d.setColor(SECTION_LABEL_COLOR);
        g2d.drawString("REWARDS", leftX, y);

        g2d.setFont(hintFont);
        g2d.setColor(new Color(120, 175, 180));
        String hint = "Tab: Filter  •  Arrows: Browse";
        int hintW = g2d.getFontMetrics().stringWidth(hint);
        g2d.drawString(hint, rightX - hintW, y);

        int chipX = leftX;
        int chipY = y + scale(7);
        int slotS = scale(24);
        int chipGap = scale(8);
        boolean hasAnyReward = false;

        if (quest.getCoinReward() > 0) {
            hasAnyReward = true;
            chipX = renderRewardChip(g2d, coinIcon, quest.getCoinReward() + " Coins", INV_TEXT_VALUE,
                    new Color(230, 180, 55), INV_TEXT_VALUE, 0, chipX, chipY, slotS, rightX) + chipGap;
        }

        if (quest.getExpReward() > 0) {
            hasAnyReward = true;
            chipX = renderRewardChip(g2d, expIcon, quest.getExpReward() + " XP", QUEST_REWARD_XP_COLOR,
                    new Color(120, 130, 235), QUEST_REWARD_XP_COLOR, 0, chipX, chipY, slotS, rightX) + chipGap;
        }

        if (quest.getItemRewards() != null && !quest.getItemRewards().isEmpty()) {
            for (Map.Entry<String, Integer> entry : quest.getItemRewards().entrySet()) {
                ItemData item = ItemDatabase.getInstance().getItemData(entry.getKey());
                if (item == null) continue;

                hasAnyReward = true;
                int qty = entry.getValue() != null ? entry.getValue() : 1;
                InventoryItem cached = itemRewardCache.computeIfAbsent(entry.getKey(), k -> new InventoryItem(k, 1));
                String label = item.name + (qty > 1 ? " x" + qty : "");
                Color rFill = item.rarity != null ? item.rarity.getColor() : null;
                Color rBorder = item.rarity != null ? item.rarity.getTextColor() : Color.WHITE;

                int neededW = estimateRewardChipWidth(g2d, label, slotS);
                if (chipX + neededW > rightX && chipX > leftX) {
                    chipX = leftX;
                    chipY += slotS + scale(4);
                }

                chipX = renderRewardChip(g2d, cached.getModel(), label, rBorder, rFill, rBorder, qty,
                        chipX, chipY, slotS, rightX) + chipGap;
            }
        }

        if (!hasAnyReward) {
            g2d.setFont(hintFont);
            g2d.setColor(MUTED_TEXT);
            g2d.drawString("Unlocks story progression", leftX, chipY + scale(14));
        }
    }

    private int estimateRewardChipWidth(Graphics2D g2d, String label, int slotS) {
        g2d.setFont(boldSmallFont);
        return slotS + scale(10) + g2d.getFontMetrics().stringWidth(label);
    }

    private int renderRewardChip(Graphics2D g2d, BufferedImage icon, String label, Color textColor, Color slotFill, Color slotBorder, int stackQty, int x, int y, int slotS, int rightX) {
        g2d.setFont(boldSmallFont);
        FontMetrics fm = g2d.getFontMetrics();
        int maxTextW = Math.max(scale(32), rightX - (x + slotS + scale(10)));
        String clipped = truncateText(label, maxTextW, fm);
        int chipW = slotS + scale(10) + fm.stringWidth(clipped);

        g2d.setColor(new Color(10, 18, 22, 215));
        g2d.fillRoundRect(x, y, chipW, slotS, scale(5), scale(5));
        g2d.setColor(new Color(70, 98, 104, 150));
        g2d.setStroke(new BasicStroke(1.0f));
        g2d.drawRoundRect(x, y, chipW, slotS, scale(5), scale(5));

        UIButtonRenderer.drawRunicSlot(g2d, x, y, slotS, slotFill, slotBorder, false);
        if (icon != null) {
            int pad = scale(3);
            g2d.drawImage(icon, x + pad, y + pad, slotS - pad * 2, slotS - pad * 2, null);
        }
        if (stackQty > 1) {
            UIButtonRenderer.drawStackCount(g2d, stackQty, x, y, slotS);
        }

        g2d.setFont(boldSmallFont);
        g2d.setColor(textColor);
        int ty = y + (slotS + fm.getAscent() - fm.getDescent()) / 2;
        g2d.drawString(clipped, x + slotS + scale(5), ty);

        return x + chipW;
    }

    private int measureBadgeWidth(Graphics2D g2d, String text) {
        g2d.setFont(tabFont);
        return g2d.getFontMetrics().stringWidth(text) + scale(10);
    }

    private String truncateText(String text, int maxWidth, FontMetrics fm) {
        if (text == null || maxWidth <= 0) return "";
        if (fm.stringWidth(text) <= maxWidth) return text;
        String ellipsis = "...";
        int ellipsisW = fm.stringWidth(ellipsis);
        int end = text.length();
        while (end > 0 && fm.stringWidth(text.substring(0, end)) + ellipsisW > maxWidth) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }

    private List<String> wrapText(String text, int maxWidth, FontMetrics fm) {
        List<String> lines = new ArrayList<>();
        if (text == null || text.isEmpty()) return lines;

        for (String paragraph : text.split("\n")) {
            String[] words = paragraph.split(" ");
            StringBuilder currentLine = new StringBuilder();
            for (String word : words) {
                if (fm.stringWidth(currentLine + " " + word) <= maxWidth) {
                    if (!currentLine.isEmpty()) currentLine.append(" ");
                    currentLine.append(word);
                }
                else {
                    if (!currentLine.isEmpty()) lines.add(currentLine.toString());
                    currentLine = new StringBuilder(word);
                }
            }
            if (!currentLine.isEmpty()) lines.add(currentLine.toString());
        }
        return lines;
    }

    private void renderButtons(Graphics g) {
        Arrays.stream(smallButtons).forEach(button -> button.render(g));
        Arrays.stream(mediumButtons).forEach(button -> button.render(g));
    }

    @Override
    public void mouseDragged(MouseEvent e) {

    }

    @Override
    public void mouseClicked(MouseEvent e) {

    }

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
        itemRewardCache.clear();
        controller.reset();
    }

    public SmallButton[] getSmallButtons() {
        return smallButtons;
    }

    public MediumButton[] getMediumButtons() {
        return mediumButtons;
    }

    public Rectangle[] getFilterTabBounds() {
        return filterTabBounds;
    }
}