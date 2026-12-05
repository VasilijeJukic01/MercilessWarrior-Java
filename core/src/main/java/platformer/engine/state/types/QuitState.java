package platformer.engine.state.types;

import platformer.engine.audio.Audio;
import platformer.engine.core.Game;
import platformer.platform.debug.logger.Logger;
import platformer.platform.debug.logger.Message;
import platformer.engine.state.AbstractState;
import platformer.engine.state.State;

import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.WindowEvent;

/**
 * The QuitState class represents the state of the game when the player decides to quit.
 * In this state, the audio player is destroyed, a warning message is logged, and the game is exited.
 */
public class QuitState extends AbstractState implements State {

    public QuitState(Game game) {
        super(game);
    }

    @Override
    public void update() {
        Audio.getInstance().getAudioPlayer().destroy();
        Logger.getInstance().notify("Destroying.", Message.WARNING);
        System.exit(0);
    }

    @Override
    public void render(Graphics g) {

    }

    @Override
    public void enter() {

    }

    @Override
    public void exit() {

    }

    @Override
    public void mouseClicked(MouseEvent e) {

    }

    @Override
    public void mousePressed(MouseEvent e) {

    }

    @Override
    public void mouseReleased(MouseEvent e) {

    }

    @Override
    public void mouseMoved(MouseEvent e) {

    }

    @Override
    public void mouseDragged(MouseEvent e) {

    }

    @Override
    public void keyPressed(KeyEvent e) {

    }

    @Override
    public void keyReleased(KeyEvent e) {

    }

    @Override
    public void windowFocusLost(WindowEvent e) {

    }

    @Override
    public void reset() {

    }

}
