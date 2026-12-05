package platformer.world.dialogue;

import lombok.Getter;
import platformer.world.dialogue.question.Question;

import java.util.List;

/**
 * Represents a dialogue in the game, containing lines of text, conditions, priority, and an optional question.
 */
@Getter
public class Dialogue {

    private String object;
    private String id;
    private String location;
    private String requiredFlag;
    private String excludeFlag;
    private boolean cutsceneOnly;
    private boolean once;
    private int priority = 0;
    private List<String> lines;
    private Question question;
    private boolean requireNight;
    private boolean requireDay;

    private boolean activated;

    /**
     * Sets the dialogue as activated if it is marked to be activated only once and has not been activated yet.
     */
    public void setActivated() {
        if (once && !activated) {
            this.activated = true;
        }
    }

    public void resetActivated() {
        this.activated = false;
    }
}