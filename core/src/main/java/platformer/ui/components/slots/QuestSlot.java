package platformer.ui.components.slots;

import lombok.Getter;
import lombok.Setter;
import platformer.world.quests.Quest;
import platformer.world.quests.QuestObjective;
import platformer.world.quests.QuestObjectiveType;
import platformer.world.quests.QuestType;

import java.awt.*;
import java.util.List;

import static platformer.shared.constants.Constants.*;
import static platformer.shared.constants.UI.*;

/**
 * Represents an interactive runic quest card inside the Quest Log list.
 */
@Getter
@Setter
public class QuestSlot {

    private static final Color CARD_BG_TOP = new Color(11, 19, 23, 235);
    private static final Color CARD_BG_BOTTOM = new Color(18, 30, 36, 240);
    private static final Color CARD_HOVER_TINT = new Color(55, 235, 225, 28);
    private static final Color CARD_BORDER = new Color(75, 100, 106, 185);
    private static final Color CARD_HOVER_BORDER = new Color(105, 230, 225, 215);

    private static final Color ACCENT_PROGRESSIVE = new Color(235, 185, 75);
    private static final Color ACCENT_REPEATABLE = new Color(65, 225, 220);
    private static final Color ACCENT_COMPLETED = new Color(95, 230, 140);

    private static final Color TRACK_BG = new Color(7, 12, 15, 235);
    private static final Color TRACK_BORDER = new Color(55, 78, 84, 175);

    private static final Font TITLE_FONT = new Font("Arial", Font.BOLD, FONT_MEDIUM);
    private static final Font SUB_FONT = new Font("Arial", Font.PLAIN, FONT_LIGHT);
    private static final Font BADGE_FONT = new Font("Arial", Font.BOLD, FONT_SMALL);

    private Quest quest;
    private int xPos, yPos;
    private int width = QUEST_SLOT_WID;
    private int height = QUEST_SLOT_HEI;
    private boolean selected;
    private boolean hovered;

    public QuestSlot(Quest quest, int xPos, int yPos) {
        this.quest = quest;
        this.xPos = xPos;
        this.yPos = yPos;
    }

    /**
     * Updates the card position and dimensions before rendering or hit-testing.
     */
    public void setBounds(int xPos, int yPos, int width, int height) {
        this.xPos = xPos;
        this.yPos = yPos;
        this.width = width;
        this.height = height;
    }

    /**
     * Renders the runic quest card, status accent bar, active objective snippet, and progress bar.
     */
    public void render(Graphics g) {
        Graphics2D g2d = (Graphics2D) g.create();
        g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        Color accent = resolveAccentColor();
        renderCardBackground(g2d, accent);
        renderQuestInfo(g2d, accent);
        if (selected) {
            renderSelectedFrame(g2d);
        }

        g2d.dispose();
    }

    private Color resolveAccentColor() {
        if (quest == null) return CARD_BORDER;
        if (quest.isCompleted()) return ACCENT_COMPLETED;
        if (quest.getType() == QuestType.REPEATABLE) return ACCENT_REPEATABLE;
        return ACCENT_PROGRESSIVE;
    }

    private void renderCardBackground(Graphics2D g2d, Color accent) {
        int arc = scale(6);
        GradientPaint bg = new GradientPaint(xPos, yPos, CARD_BG_TOP, xPos, yPos + height, CARD_BG_BOTTOM);
        g2d.setPaint(bg);
        g2d.fillRoundRect(xPos, yPos, width, height, arc, arc);

        g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), selected ? 34 : 18));
        g2d.fillRoundRect(xPos + 1, yPos + 1, width - 2, height - 2, arc, arc);

        if (hovered && !selected) {
            g2d.setColor(CARD_HOVER_TINT);
            g2d.fillRoundRect(xPos + 1, yPos + 1, width - 2, height - 2, arc, arc);
        }

        int barW = scale(3);
        int barPad = scale(5);
        g2d.setColor(accent);
        g2d.fillRoundRect(xPos + scale(4), yPos + barPad, barW, height - barPad * 2, scale(2), scale(2));

        g2d.setColor(hovered ? CARD_HOVER_BORDER : CARD_BORDER);
        g2d.setStroke(new BasicStroke(1.2f));
        g2d.drawRoundRect(xPos, yPos, width, height, arc, arc);
    }

    private void renderSelectedFrame(Graphics2D g2d) {
        float pulse = (float) (0.72 + 0.28 * Math.sin(System.currentTimeMillis() / 180.0));
        int arc = scale(6);

        g2d.setColor(new Color(45, 240, 230, (int) (90 * pulse)));
        g2d.setStroke(new BasicStroke(scale(2.4)));
        g2d.drawRoundRect(xPos - 1, yPos - 1, width + 2, height + 2, arc + 2, arc + 2);

        g2d.setColor(new Color(175, 255, 250, 245));
        g2d.setStroke(new BasicStroke(scale(1.2)));
        g2d.drawRoundRect(xPos, yPos, width, height, arc, arc);

        int c = scale(5);
        g2d.setColor(Color.WHITE);
        g2d.setStroke(new BasicStroke(scale(1.5)));
        g2d.drawLine(xPos - 1, yPos - 1, xPos + c, yPos - 1);
        g2d.drawLine(xPos - 1, yPos - 1, xPos - 1, yPos + c);
        g2d.drawLine(xPos + width + 1, yPos - 1, xPos + width + 1 - c, yPos - 1);
        g2d.drawLine(xPos + width + 1, yPos - 1, xPos + width + 1, yPos + c);
        g2d.drawLine(xPos - 1, yPos + height + 1, xPos + c, yPos + height + 1);
        g2d.drawLine(xPos - 1, yPos + height + 1, xPos - 1, yPos + height + 1 - c);
        g2d.drawLine(xPos + width + 1, yPos + height + 1, xPos + width + 1 - c, yPos + height + 1);
        g2d.drawLine(xPos + width + 1, yPos + height + 1, xPos + width + 1, yPos + height + 1 - c);
    }

    private void renderQuestInfo(Graphics2D g2d, Color accent) {
        int contentX = xPos + scale(12);
        int rightEdge = xPos + width - scale(9);

        if (quest == null) {
            g2d.setFont(SUB_FONT);
            g2d.setColor(new Color(140, 155, 160));
            g2d.drawString("Empty", contentX, yPos + height / 2);
            return;
        }

        String tagText = resolveTagLabel();
        g2d.setFont(BADGE_FONT);
        FontMetrics fmBadge = g2d.getFontMetrics();
        int badgePadX = scale(5);
        int badgeW = fmBadge.stringWidth(tagText) + badgePadX * 2;
        int badgeH = fmBadge.getHeight() + scale(2);
        int badgeX = rightEdge - badgeW;
        int badgeY = yPos + scale(6);

        g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 55));
        g2d.fillRoundRect(badgeX, badgeY, badgeW, badgeH, scale(4), scale(4));
        g2d.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 175));
        g2d.setStroke(new BasicStroke(1.0f));
        g2d.drawRoundRect(badgeX, badgeY, badgeW, badgeH, scale(4), scale(4));
        g2d.setColor(accent);
        g2d.drawString(tagText, badgeX + badgePadX, badgeY + fmBadge.getAscent() + scale(1));

        g2d.setFont(TITLE_FONT);
        FontMetrics fmTitle = g2d.getFontMetrics();
        int maxTitleW = badgeX - contentX - scale(6);
        String title = truncateText(quest.getName(), maxTitleW, fmTitle);
        g2d.setColor(quest.isCompleted() ? new Color(210, 240, 220) : new Color(238, 246, 246));
        g2d.drawString(title, contentX, yPos + scale(16));

        double progressRatio = calculateOverallProgress();
        String subtitle = buildObjectiveSnippet();
        g2d.setFont(SUB_FONT);
        FontMetrics fmSub = g2d.getFontMetrics();
        String clippedSub = truncateText(subtitle, rightEdge - contentX, fmSub);
        g2d.setColor(quest.isCompleted() ? ACCENT_COMPLETED : new Color(175, 195, 198));
        g2d.drawString(clippedSub, contentX, yPos + scale(30));

        String pctText = (int) Math.round(progressRatio * 100.0) + "%";
        g2d.setFont(BADGE_FONT);
        FontMetrics fmPct = g2d.getFontMetrics();
        int pctW = fmPct.stringWidth(pctText);
        int barX = contentX;
        int barY = yPos + scale(39);
        int barW = rightEdge - barX - pctW - scale(6);
        int barH = scale(6);

        if (barW > scale(16)) {
            g2d.setColor(TRACK_BG);
            g2d.fillRoundRect(barX, barY, barW, barH, scale(3), scale(3));
            int fillW = (int) Math.round(barW * Math.max(0.0, Math.min(1.0, progressRatio)));
            if (fillW > 0) {
                g2d.setColor(accent);
                g2d.fillRoundRect(barX, barY, Math.max(scale(3), fillW), barH, scale(3), scale(3));
            }
            g2d.setColor(TRACK_BORDER);
            g2d.setStroke(new BasicStroke(1.0f));
            g2d.drawRoundRect(barX, barY, barW, barH, scale(3), scale(3));
        }

        g2d.setColor(quest.isCompleted() ? ACCENT_COMPLETED : new Color(195, 215, 218));
        g2d.drawString(pctText, rightEdge - pctW, barY + barH);
    }

    private String resolveTagLabel() {
        if (quest.isCompleted()) return "DONE";
        if (quest.getType() == QuestType.REPEATABLE) return "REPEAT";
        if (quest.getLevelRequirement() > 0) return "LVL " + quest.getLevelRequirement();
        return "ACTIVE";
    }

    private String buildObjectiveSnippet() {
        if (quest.isCompleted()) return "Quest completed";
        List<QuestObjective> objectives = quest.getObjectives();
        if (objectives == null || objectives.isEmpty()) return "In progress";

        int idx = Math.max(0, Math.min(quest.getActiveObjectiveIndex(), objectives.size() - 1));
        QuestObjective obj = objectives.get(idx);
        boolean showCounter = !obj.isHideCounter() && !(obj.getType() == QuestObjectiveType.INTERACT && obj.getRequiredAmount() <= 1);
        String desc = obj.getDescription() != null ? obj.getDescription() : "In progress";
        if (showCounter) {
            return desc + " (" + obj.getCurrentAmount() + "/" + obj.getRequiredAmount() + ")";
        }
        return desc;
    }

    private double calculateOverallProgress() {
        if (quest == null) return 0.0;
        if (quest.isCompleted()) return 1.0;
        List<QuestObjective> objectives = quest.getObjectives();
        if (objectives == null || objectives.isEmpty()) return 0.0;

        int total = objectives.size();
        int idx = Math.max(0, Math.min(quest.getActiveObjectiveIndex(), total - 1));
        QuestObjective activeObj = objectives.get(idx);
        double stepProgress = Math.min(1.0, (double) activeObj.getCurrentAmount() / Math.max(1, activeObj.getRequiredAmount()));
        return (idx + stepProgress) / total;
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

    public boolean isCompleted() {
        return quest != null && quest.isCompleted();
    }

    public boolean isPointInSlot(int x, int y) {
        return (x >= xPos && x <= xPos + width && y >= yPos && y <= yPos + height);
    }
}