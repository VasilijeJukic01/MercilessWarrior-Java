package platformer.world.dialogue;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import platformer.engine.animation.AssetManager;
import platformer.shared.constants.Constants;
import platformer.engine.controller.KeyboardController;
import platformer.engine.core.Framework;
import platformer.engine.core.GameContext;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.event.EventBus;
import platformer.engine.event.events.FightInitiatedEvent;
import platformer.engine.event.events.ui.OverlayChangeEvent;
import platformer.world.dialogue.question.Answer;
import platformer.gameplay.entities.player.Player;
import platformer.world.gameObjects.GameObject;
import platformer.world.gameObjects.ObjType;
import platformer.world.gameObjects.ObjectManager;
import platformer.world.gameObjects.npc.DialogueBehavior;
import platformer.world.gameObjects.npc.Npc;
import platformer.world.gameObjects.npc.NpcType;
import platformer.gameplay.inventory.item.InventoryItem;
import platformer.engine.state.types.PlayingState;
import platformer.ui.overlays.DialogueOverlay;
import platformer.ui.overlays.OverlayManager;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Manages loading, filtering, deterministic priority selection, shuffle-bag randomization, and execution of dialogues.
 */
public class DialogueManager {

    private static final String SEEN_FLAG_PREFIX = "DLG_SEEN_";

    private GameContext context;
    private DialogueOverlay overlay;
    private OverlayManager overlayManager;

    private final Map<String, List<Dialogue>> dialogues;
    private final Map<String, Deque<String>> shuffleBags = new HashMap<>();
    private final Map<String, Set<String>> poolSignatures = new HashMap<>();
    private final Map<String, String> lastPlayedIds = new HashMap<>();
    private final Random random = new Random();

    public DialogueManager() {
        this.dialogues = new HashMap<>();
        readDialogueFile();
    }

    public void wire(GameContext context) {
        this.overlayManager = context.getOverlayManager();
        this.context = context;
    }

    private DialogueOverlay getOverlay() {
        if (this.overlay == null && this.overlayManager != null) {
            this.overlay = (DialogueOverlay) this.overlayManager.getOverlays().get(PlayingState.DIALOGUE);
        }
        return this.overlay;
    }

    private void readDialogueFile() {
        Gson gson = new Gson();
        Type dialogueFileType = new TypeToken<DialogueFile>() {}.getType();
        List<String> dialogueFiles = AssetManager.getInstance().getAssetPaths("/dialogues/", ".json");

        for (String path : dialogueFiles) {
            try (InputStream is = AssetManager.getInstance().getResourceAsStream(path);
                 InputStreamReader reader = new InputStreamReader(is, StandardCharsets.UTF_8)) {
                DialogueFile dialogueFile = gson.fromJson(reader, dialogueFileType);
                if (dialogueFile == null || dialogueFile.getDialogues() == null) continue;

                for (Dialogue dialogue : dialogueFile.getDialogues()) {
                    replacePlaceholders(dialogue);
                    String key = dialogue.getObject();
                    dialogues.putIfAbsent(key, new ArrayList<>());
                    dialogues.get(key).add(dialogue);
                }
            } catch (Exception e) {
                Logger.getInstance().notify("Reading dialogue file failed (" + path + "): " + e.getMessage(), Message.ERROR);
            }
        }
    }

    private void replacePlaceholders(Dialogue dialogue) {
        if ("Board".equals(dialogue.getObject())) {
            KeyboardController kbc = Framework.getInstance().getKeyboardController();
            for (int i = 0; i < dialogue.getLines().size(); i++) {
                String line = dialogue.getLines().get(i);
                line = line.replace("%%JUMP%%", kbc.getKeyName("Jump").toUpperCase());
                line = line.replace("%%ATTACK%%", kbc.getKeyName("Attack").toUpperCase());
                dialogue.getLines().set(i, line);
            }
        }
    }

    /**
     * Activates the highest-priority eligible dialogue for the specified game object using a 4-tier waterfall and non-repeating shuffle-bag selection.
     *
     * @param id     the dialogue lookup key
     * @param object the intersecting game object
     */
    public void activateDialogue(String id, GameObject object) {
        List<Dialogue> availableDialogues = getDialogues(id);
        if (availableDialogues.isEmpty()) return;

        Dialogue dialogue = selectDialogue(id, availableDialogues, object);
        if (dialogue == null) return;

        if (getOverlay() != null) getOverlay().reset();
        EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.DIALOGUE));
        markDialogueActivated(dialogue);
        setDialogueObject(dialogue, object);
    }

    private Dialogue selectDialogue(String lookupKey, List<Dialogue> available, GameObject object) {
        List<Dialogue> tier1Questions = available.stream()
                .filter(d -> d.getQuestion() != null)
                .collect(Collectors.toList());
        if (!tier1Questions.isEmpty()) {
            List<Dialogue> onceQuestions = tier1Questions.stream()
                    .filter(Dialogue::isOnce)
                    .collect(Collectors.toList());
            List<Dialogue> pool = onceQuestions.isEmpty() ? tier1Questions : onceQuestions;
            return pickFromPool(lookupKey, pool, object);
        }
        List<Dialogue> tier2Once = available.stream()
                .filter(Dialogue::isOnce)
                .collect(Collectors.toList());

        if (!tier2Once.isEmpty()) return tier2Once.get(0);
        int maxPriority = available.stream().mapToInt(Dialogue::getPriority).max().orElse(0);
        List<Dialogue> tierPool = (maxPriority > 0) ? available.stream().filter(d -> d.getPriority() == maxPriority).collect(Collectors.toList()) : available;

        return pickFromPool(lookupKey, tierPool, object);
    }

    private Dialogue pickFromPool(String lookupKey, List<Dialogue> pool, GameObject object) {
        if (pool.size() == 1) {
            Dialogue single = pool.get(0);
            lastPlayedIds.put(lookupKey, getDialogueKey(single));
            return single;
        }

        if (object instanceof Npc npc && npc.getDialogueBehavior() == DialogueBehavior.SEQUENTIAL) {
            int index = Math.min(npc.getDialogueIndicator(), pool.size() - 1);
            Dialogue chosen = pool.get(index);
            lastPlayedIds.put(lookupKey, getDialogueKey(chosen));
            return chosen;
        }

        return pickFromShuffleBag(lookupKey, pool);
    }

    /**
     * Draws a dialogue from a per-object shuffle bag so all eligible lines play evenly with zero back-to-back repeats.
     */
    private Dialogue pickFromShuffleBag(String lookupKey, List<Dialogue> pool) {
        Map<String, Dialogue> byKey = new LinkedHashMap<>();
        for (Dialogue d : pool) {
            byKey.put(getDialogueKey(d), d);
        }

        Set<String> currentSignature = byKey.keySet();
        Set<String> previousSignature = poolSignatures.get(lookupKey);
        Deque<String> bag = shuffleBags.computeIfAbsent(lookupKey, k -> new ArrayDeque<>());

        if (previousSignature == null || !previousSignature.equals(currentSignature)) {
            bag.clear();
            poolSignatures.put(lookupKey, new HashSet<>(currentSignature));
        }

        if (bag.isEmpty()) {
            List<String> freshKeys = new ArrayList<>(currentSignature);
            Collections.shuffle(freshKeys, random);
            String lastPlayed = lastPlayedIds.get(lookupKey);
            if (freshKeys.size() > 1 && Objects.equals(freshKeys.get(0), lastPlayed)) {
                Collections.swap(freshKeys, 0, freshKeys.size() - 1);
            }
            bag.addAll(freshKeys);
        }

        String chosenKey = bag.pollFirst();
        Dialogue chosen = byKey.getOrDefault(chosenKey, pool.get(0));
        lastPlayedIds.put(lookupKey, getDialogueKey(chosen));
        return chosen;
    }

    private String getDialogueKey(Dialogue d) {
        if (d.getId() != null && !d.getId().isBlank()) return d.getId();
        return String.valueOf(System.identityHashCode(d));
    }

    private boolean isDialogueSeen(Dialogue d) {
        if (!d.isOnce()) return false;
        if (d.isActivated()) return true;
        if (d.getId() != null && !d.getId().isBlank() && context != null && context.getWorldMemoryManager() != null) {
            return context.getWorldMemoryManager().hasFlag(SEEN_FLAG_PREFIX + d.getId());
        }
        return false;
    }

    private void markDialogueActivated(Dialogue d) {
        if (!d.isOnce()) return;
        d.setActivated();
        if (d.getId() != null && !d.getId().isBlank() && context != null && context.getWorldMemoryManager() != null) {
            context.getWorldMemoryManager().addFlag(SEEN_FLAG_PREFIX + d.getId());
        }
    }

    private void setDialogueObject(Dialogue dialogue, GameObject object) {
        getOverlay().setDialogues(dialogue, object);
    }

    /**
     * Accepts the current question in the dialogue.
     */
    public void acceptQuestion() {
        if (getOverlay().getQuestion() == null || !getOverlay().isOnLastQuestion()) return;
        Answer acceptAnswer = getOverlay().getQuestion().getAnswers().get(0);
        executeAnswer(acceptAnswer, true);
    }

    /**
     * Declines the current question in the dialogue.
     */
    public void declineQuestion() {
        if (getOverlay().getQuestion() == null || !getOverlay().isOnLastQuestion()) return;
        List<Answer> answers = getOverlay().getQuestion().getAnswers();
        if (answers.size() > 1) executeAnswer(answers.get(1), false);
        else {
            EventBus.getInstance().publish(new OverlayChangeEvent(null));
            getOverlay().reset();
        }
    }

    private void executeAnswer(Answer answer, boolean isAccept) {
        Player player = context.getPlayer();

        if (answer.getDamagePlayer() > 0 && player != null) {
            player.getFeedbackHandler().onPlayerDamaged(answer.getDamagePlayer());
            player.applyStatusDamage(-answer.getDamagePlayer());
        }

        if (answer.getQuest() != null) startQuestIfNeeded(answer.getQuest());
        else if (answer.getNext() != null && answer.getNext().startsWith("Quest: ")) {
            startQuestIfNeeded(answer.getNext().replace("Quest: ", ""));
        }

        if (answer.getRequiredItems() != null || answer.getRequiredCoins() > 0) {
            Map<String, Integer> items = answer.getRequiredItems() != null ? answer.getRequiredItems() : Collections.emptyMap();
            if (!player.getInventory().hasAndConsumeResources(items, answer.getRequiredCoins(), player)) {
                NpcType speaker = (context.getObjectManager().getIntersection() instanceof Npc npc) ? npc.getNpcType() : null;
                getOverlay().reset();
                activateDialogueById(answer.getFailureDialogue(), speaker);
                return;
            }
        }

        if (answer.getSetFlag() != null && !answer.getSetFlag().isEmpty()) {
            for (String flag : answer.getSetFlag().split(",")) {
                context.getWorldMemoryManager().addFlag(flag.trim());
            }
            context.getObjectManager().applyObjectMetadata();
        }

        if (answer.getRewardCoins() > 0) {
            player.changeCoins(answer.getRewardCoins());
        }
        if (answer.getRewardExp() > 0) {
            player.changeExp(answer.getRewardExp());
        }
        if (answer.getRewardItems() != null) {
            answer.getRewardItems().forEach((itemId, amount) -> {
                InventoryItem item = new InventoryItem(itemId, amount);
                player.getInventory().addItemToBackpack(item);
                if (item.getData() != null) {
                    context.getEffectManager().spawnItemPickupText("+" + amount + " " + item.getData().name, player, Constants.ITEM_TEXT_COLOR);
                }
            });
        }

        if (answer.getObjectiveText() != null) {
            String targetQuest = (answer.getObjectiveQuest() != null) ? answer.getObjectiveQuest() : answer.getCompleteQuest();
            context.getQuestManager().updateActiveObjectiveText(targetQuest, answer.getObjectiveText());
        }

        if (answer.getCompleteQuest() != null) {
            context.getQuestManager().completeQuestByName(answer.getCompleteQuest());
        }

        if (answer.getCutscene() != null) {
            EventBus.getInstance().publish(new OverlayChangeEvent(null));
            getOverlay().reset();
            context.getCutsceneManager().startCutsceneById(answer.getCutscene());
            return;
        }

        if (answer.getFollowUpDialogue() != null) {
            NpcType speaker = (context.getObjectManager().getIntersection() instanceof Npc npc) ? npc.getNpcType() : null;
            getOverlay().reset();
            activateDialogueById(answer.getFollowUpDialogue(), speaker);
            return;
        }

        if ("FIGHT_RORIC".equals(answer.getNext())) {
            EventBus.getInstance().publish(new OverlayChangeEvent(null));
            getOverlay().reset();
            EventBus.getInstance().publish(new FightInitiatedEvent("RORIC"));
            return;
        }

        if (isAccept) updateDialogue("QUESTION");
        else {
            if (context.getObjectManager().getIntersection() instanceof Npc npc) {
                npc.increaseDialogueIndicator();
            }
            EventBus.getInstance().publish(new OverlayChangeEvent(null));
            getOverlay().reset();
        }
    }

    private void startQuestIfNeeded(String questName) {
        if (!context.getQuestManager().isQuestActive(questName) && !context.getQuestManager().isQuestCompleted(questName)) {
            context.getQuestManager().startNPCQuest(questName);
        }
    }

    /**
     * Updates the dialogue state.
     * If the dialogue is finished, it sets the appropriate overlay based on the intersecting object.
     * <p>
     * @param type the dialogue type
     */
    public void updateDialogue(String type) {
        if (getOverlay().isOnLastQuestion() && type.equals("STANDARD")) {
            getOverlay().skipLetterAnim();
            return;
        }
        if (!getOverlay().next()) {
            ObjectManager objectManager = context.getGameState().getObjectManager();
            String intersect = objectManager.getIntersectingObject();

            if ("Blacksmith".equals(intersect) || "NpcBlacksmith".equals(intersect)) {
                if (objectManager.getIntersection() instanceof Npc npc) {
                    npc.increaseDialogueIndicator();
                }
                EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.BLACKSMITH));
            }
            else if ("Shop".equals(intersect))
                EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.SHOP));
            else if ("SaveTotem".equals(intersect))
                EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.SAVE));
            else if (intersect != null && intersect.contains("Npc")) {
                if (objectManager.getIntersection() instanceof Npc npc) {
                    npc.increaseDialogueIndicator();
                }
                EventBus.getInstance().publish(new OverlayChangeEvent(null));
            }
            else EventBus.getInstance().publish(new OverlayChangeEvent(null));

            getOverlay().reset();
        }
    }

    /**
     * Activates a specific dialogue entry by its unique ID in dialogues.json.
     *
     * @param dialogueId  The unique ID of the dialogue entry.
     * @param speakerType Optional NPC type used to display the speaker's portrait and name.
     */
    public void activateDialogueById(String dialogueId, NpcType speakerType) {
        if (dialogueId == null) return;
        for (List<Dialogue> list : dialogues.values()) {
            for (Dialogue d : list) {
                if (dialogueId.equals(d.getId())) {
                    if (getOverlay() != null) getOverlay().reset();
                    EventBus.getInstance().publish(new OverlayChangeEvent(PlayingState.DIALOGUE));
                    markDialogueActivated(d);

                    NpcType resolvedSpeaker = (speakerType != null) ? speakerType : resolveNpcTypeFromObjectKey(d.getObject());
                    GameObject speakerObj = null;
                    if (resolvedSpeaker != null) {
                        speakerObj = context.getObjectManager().getNpcByType(resolvedSpeaker);
                        if (speakerObj == null) {
                            speakerObj = new Npc(ObjType.NPC, 0, 0, resolvedSpeaker);
                        }
                    }
                    setDialogueObject(d, speakerObj);
                    return;
                }
            }
        }
    }

    private NpcType resolveNpcTypeFromObjectKey(String objectKey) {
        if (objectKey == null || !objectKey.startsWith("Npc")) return null;
        String target = objectKey.substring(3);
        for (NpcType type : NpcType.values()) {
            if (type.name().replace("_", "").equalsIgnoreCase(target)) {
                return type;
            }
        }
        return null;
    }

    private List<Dialogue> getDialogues(String id) {
        String lookupId = id;
        if (!dialogues.containsKey(lookupId) && lookupId.startsWith("Npc")) {
            lookupId = lookupId.substring(3);
        }
        if (!dialogues.containsKey(lookupId)) return Collections.emptyList();
        String currentLocation = context.getInteriorManager().isInterior() ? context.getInteriorManager().getCurrentInteriorId() : "main_map";

        return dialogues.get(lookupId).stream()
                .filter(d -> !isDialogueSeen(d))
                .filter(d -> !d.isCutsceneOnly())
                .filter(d -> d.getLocation() == null || d.getLocation().equals(currentLocation))
                .filter(d -> hasAllRequiredFlags(d.getRequiredFlag()))
                .filter(d -> hasNoExcludedFlags(d.getExcludeFlag()))
                .filter(this::matchesTimeOfDay)
                .collect(Collectors.toList());
    }

    private boolean hasAllRequiredFlags(String requiredFlags) {
        if (requiredFlags == null || requiredFlags.isBlank()) return true;
        for (String flag : requiredFlags.split(",")) {
            if (!context.getWorldMemoryManager().hasFlag(flag.trim())) return false;
        }
        return true;
    }

    private boolean hasNoExcludedFlags(String excludedFlags) {
        if (excludedFlags == null || excludedFlags.isBlank()) return true;
        for (String flag : excludedFlags.split(",")) {
            if (context.getWorldMemoryManager().hasFlag(flag.trim())) return false;
        }
        return true;
    }

    private boolean matchesTimeOfDay(Dialogue d) {
        if (!d.isRequireNight() && !d.isRequireDay()) return true;
        if (context == null || context.getTimeCycleManager() == null) return true;
        boolean isDark = context.getTimeCycleManager().isNight() || context.getTimeCycleManager().getNightFactor() >= 0.5f;
        if (d.isRequireNight()) return isDark;
        return !isDark;
    }

    /**
     * Resets transient dialogue state and shuffle bags when loading a different save slot.
     */
    public void resetDialogues() {
        dialogues.values().forEach(list -> list.forEach(Dialogue::resetActivated));
        shuffleBags.clear();
        poolSignatures.clear();
        lastPlayedIds.clear();
    }
}