package platformer.engine.state;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;

/**
 * Interface for top-level game states.
 * Lifecycle and input callbacks default to no-ops so menu states only override the hooks they need.
 */
public interface State {

    /**
     * Updates the state.
     */
    void update();

    /**
     * Renders the state.
     *
     * @param g the graphics object
     */
    void render(Graphics g);

    default void enter() {}

    default void exit() {}

    default void mouseClicked(MouseEvent e) {}

    default void mousePressed(MouseEvent e) {}

    default void mouseReleased(MouseEvent e) {}

    default void mouseMoved(MouseEvent e) {}

    default void mouseDragged(MouseEvent e) {}

    default void keyPressed(KeyEvent e) {}

    default void keyReleased(KeyEvent e) {}

    default void windowFocusLost(WindowEvent e) {}

    default void reset() {}
}