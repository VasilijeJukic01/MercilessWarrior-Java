package platformer.ui.overlays.controller;

import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;
import platformer.engine.core.GameContext;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.ui.OverlayChangeEvent;
import platformer.ui.buttons.AbstractButton;
import platformer.ui.buttons.ButtonType;
import platformer.ui.components.slots.QuestSlot;
import platformer.ui.overlays.screens.QuestOverlay;
import platformer.world.quests.Quest;
import platformer.world.quests.QuestType;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import static platformer.shared.constants.UI.QUEST_SLOT_CAP;

/**
 * Handles user input, category filtering, hover state, and pagination for the Quest Log overlay.
 */
public class QuestViewController {

    public enum FilterTab {
        ALL("ALL"),
        ACTIVE("ACTIVE"),
        REPEATABLE("REPEAT"),
        COMPLETED("DONE");

        private final String label;

        FilterTab(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    private final GameContext context;
    private final QuestOverlay questOverlay;

    private FilterTab activeFilter = FilterTab.ALL;
    private int currentPage = 0;
    private int selectedQuest = 0;
    private int hoveredSlotIndex = -1;
    private int hoveredFilterIndex = -1;

    public QuestViewController(GameContext context, QuestOverlay questOverlay) {
        this.context = context;
        this.questOverlay = questOverlay;
    }

    /**
     * Returns the current quest slots filtered by the selected tab.
     */
    public List<QuestSlot> getFilteredSlots() {
        List<QuestSlot> allSlots = context.getQuestManager().getSlots();
        List<QuestSlot> filtered = new ArrayList<>();
        if (allSlots == null) return filtered;

        for (QuestSlot slot : allSlots) {
            Quest quest = slot.getQuest();
            if (quest == null) continue;

            boolean match = switch (activeFilter) {
                case ALL -> true;
                case ACTIVE -> !quest.isCompleted();
                case REPEATABLE -> quest.getType() == QuestType.REPEATABLE;
                case COMPLETED -> quest.isCompleted();
            };
            if (match) filtered.add(slot);
        }
        return filtered;
    }

    /**
     * Keeps selection and page indices clamped when quest state changes.
     */
    public void update() {
        List<QuestSlot> slots = getFilteredSlots();
        if (slots.isEmpty()) {
            selectedQuest = 0;
            currentPage = 0;
            return;
        }

        if (selectedQuest >= slots.size()) {
            selectedQuest = slots.size() - 1;
        }
        int maxPage = (slots.size() - 1) / QUEST_SLOT_CAP;
        if (currentPage > maxPage) {
            currentPage = maxPage;
        }
    }

    public void mouseClicked(MouseEvent e) {

    }

    public void mousePressed(MouseEvent e) {
        setMousePressed(e, questOverlay.getSmallButtons());
        setMousePressed(e, questOverlay.getMediumButtons());

        if (checkFilterTabClick(e)) {
            Audio.getInstance().getAudioPlayer().playSound(Sound.BTN_CLICK);
            return;
        }

        List<QuestSlot> slots = getFilteredSlots();
        int start = currentPage * QUEST_SLOT_CAP;
        for (int i = 0; i < QUEST_SLOT_CAP; i++) {
            int slotIndex = start + i;
            if (slotIndex < slots.size()) {
                QuestSlot slot = slots.get(slotIndex);
                if (slot.isPointInSlot(e.getX(), e.getY())) {
                    if (selectedQuest != slotIndex) {
                        selectedQuest = slotIndex;
                        Audio.getInstance().getAudioPlayer().playSound(Sound.BTN_CLICK);
                    }
                    break;
                }
            }
        }
    }

    public void mouseReleased(MouseEvent e) {
        releaseSmallButtons(e);
        releaseMediumButtons(e);
        Arrays.stream(questOverlay.getSmallButtons()).forEach(AbstractButton::resetMouseSet);
        Arrays.stream(questOverlay.getMediumButtons()).forEach(AbstractButton::resetMouseSet);
    }

    public void mouseMoved(MouseEvent e) {
        setMouseMoved(e, questOverlay.getSmallButtons());
        setMouseMoved(e, questOverlay.getMediumButtons());

        hoveredFilterIndex = -1;
        Rectangle[] tabs = questOverlay.getFilterTabBounds();
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i].contains(e.getPoint())) {
                hoveredFilterIndex = i;
                break;
            }
        }

        hoveredSlotIndex = -1;
        List<QuestSlot> slots = getFilteredSlots();
        int start = currentPage * QUEST_SLOT_CAP;
        for (int i = 0; i < QUEST_SLOT_CAP; i++) {
            int slotIndex = start + i;
            if (slotIndex < slots.size() && slots.get(slotIndex).isPointInSlot(e.getX(), e.getY())) {
                hoveredSlotIndex = slotIndex;
                break;
            }
        }
    }

    public void keyPressed(KeyEvent e) {

    }

    public void keyReleased(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.VK_TAB) {
            FilterTab[] tabs = FilterTab.values();
            activeFilter = tabs[(activeFilter.ordinal() + 1) % tabs.length];
            currentPage = 0;
            selectedQuest = 0;
            Audio.getInstance().getAudioPlayer().playSound(Sound.BTN_CLICK);
            return;
        }

        List<QuestSlot> slots = getFilteredSlots();
        int listSize = slots.size();
        if (listSize == 0) return;

        switch (e.getKeyCode()) {
            case KeyEvent.VK_LEFT -> prevPage();
            case KeyEvent.VK_RIGHT -> nextPage();
            case KeyEvent.VK_UP -> selectedQuest = Math.max(0, selectedQuest - 1);
            case KeyEvent.VK_DOWN -> selectedQuest = Math.min(listSize - 1, selectedQuest + 1);
            default -> {}
        }

        int pageOfSelected = selectedQuest / QUEST_SLOT_CAP;
        if (pageOfSelected != currentPage) {
            currentPage = pageOfSelected;
        }
    }

    private boolean checkFilterTabClick(MouseEvent e) {
        Rectangle[] tabs = questOverlay.getFilterTabBounds();
        FilterTab[] values = FilterTab.values();
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i].contains(e.getPoint())) {
                activeFilter = values[i];
                currentPage = 0;
                selectedQuest = 0;
                return true;
            }
        }
        return false;
    }

    private void releaseSmallButtons(MouseEvent e) {
        for (AbstractButton button : questOverlay.getSmallButtons()) {
            if (isMouseInButton(e, button) && button.isMousePressed()) {
                if (button.getButtonType() == ButtonType.PREV) prevPage();
                else if (button.getButtonType() == ButtonType.NEXT) nextPage();
                break;
            }
        }
    }

    private void releaseMediumButtons(MouseEvent e) {
        for (AbstractButton button : questOverlay.getMediumButtons()) {
            if (isMouseInButton(e, button) && button.isMousePressed()) {
                if (Objects.requireNonNull(button.getButtonType()) == ButtonType.CLOSE) {
                    EventBus.getInstance().publish(new OverlayChangeEvent(null));
                }
                break;
            }
        }
    }

    private void prevPage() {
        if (currentPage > 0) {
            currentPage--;
            selectedQuest = currentPage * QUEST_SLOT_CAP;
        }
    }

    private void nextPage() {
        List<QuestSlot> slots = getFilteredSlots();
        if ((currentPage + 1) * QUEST_SLOT_CAP < slots.size()) {
            currentPage++;
            selectedQuest = currentPage * QUEST_SLOT_CAP;
        }
    }

    public void reset() {
        hoveredSlotIndex = -1;
        hoveredFilterIndex = -1;
    }

    private void setMousePressed(MouseEvent e, AbstractButton[] buttons) {
        Arrays.stream(buttons)
                .filter(button -> isMouseInButton(e, button))
                .findFirst()
                .ifPresent(button -> button.setMousePressed(true));
    }

    private void setMouseMoved(MouseEvent e, AbstractButton[] buttons) {
        Arrays.stream(buttons).forEach(button -> button.setMouseOver(false));
        Arrays.stream(buttons)
                .filter(button -> isMouseInButton(e, button))
                .findFirst()
                .ifPresent(button -> button.setMouseOver(true));
    }

    private boolean isMouseInButton(MouseEvent e, AbstractButton button) {
        return button.getButtonHitBox().contains(e.getX(), e.getY());
    }

    public FilterTab getActiveFilter() {
        return activeFilter;
    }

    public int getCurrentPage() {
        return currentPage;
    }

    public int getSelectedQuest() {
        return selectedQuest;
    }

    public int getHoveredSlotIndex() {
        return hoveredSlotIndex;
    }

    public int getHoveredFilterIndex() {
        return hoveredFilterIndex;
    }
}