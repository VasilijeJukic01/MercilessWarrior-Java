package platformer.model.entities.enemies.boss.roric;

import platformer.audio.Audio;
import platformer.audio.types.Sound;

/**
 * Encapsulates all bow, beam, wind, teleport, and clone audio playback for the Roric boss fight.
 * Uses existing engine SFX as clean placeholders until custom Roric SFX are generated and swapped in.
 */
// TODO: Update Audio
public class RoricAudioHandler {

    public void playArrowShot() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
    }

    public void playSniperShot() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.LANCER_ORB_LAUNCH);
        Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
    }

    public void playFanVolley() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.ANITA_WIND_SPELL);
        Audio.getInstance().getAudioPlayer().playSound(Sound.ARROW);
    }

    public void playBeamCharge() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.LANCER_CHARGE);
    }

    public void playBeamFire() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.LIGHTNING_1);
    }

    public void playBladeStrike() {
        Audio.getInstance().getAudioPlayer().playSlashSound();
    }

    public void playArrowRain() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.ANITA_WIND_SPELL);
    }

    public void playTeleport() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.DASH);
    }

    public void playCloneSummon() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.GHOUL_REVEAL);
    }

    public void playCloneShatter() {
        Audio.getInstance().getAudioPlayer().playBlockSound("Player");
        Audio.getInstance().getAudioPlayer().playSound(Sound.GHOUL_HIDE);
    }

    public void playOrbVolley() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.LANCER_ORB_LAUNCH);
    }
}