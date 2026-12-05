package platformer.gameplay.entities.enemies.boss.roric;

import platformer.engine.audio.Audio;
import platformer.engine.audio.types.Sound;

import java.util.Random;

/**
 * Encapsulates all bow, beam, wind, teleport, clone, nova, and vocal audio playback for the Roric boss fight.
 */
public class RoricAudioHandler {

    private static final Sound[] ARROW_SHOOT_SOUNDS = {
            Sound.RORIC_ARROW_SHOOT_1, Sound.RORIC_ARROW_SHOOT_2
    };
    private static final Sound[] BLADE_STRIKE_SOUNDS = {
            Sound.RORIC_BLADE_STRIKE_1, Sound.RORIC_BLADE_STRIKE_2
    };
    private static final Sound[] CLONE_SHATTER_SOUNDS = {
            Sound.RORIC_CLONE_SHATTER_1, Sound.RORIC_CLONE_SHATTER_2
    };
    private static final Sound[] ATTACK_VOICE_SOUNDS = {
            Sound.RORIC_HAH_1, Sound.RORIC_HAH_2, Sound.RORIC_HYAH
    };
    private static final Sound[] CAST_VOICE_SOUNDS = {
            Sound.RORIC_HMPH_1, Sound.RORIC_HMPH_2
    };

    private final Random rand = new Random();
    private long lastVoiceMs = 0L;
    private long lastTeleportMs = 0L;

    public void playBattleCry() {
        long now = System.currentTimeMillis();
        if (now - lastVoiceMs >= 2400L) {
            lastVoiceMs = now;
            playRandom(ATTACK_VOICE_SOUNDS);
        }
    }

    public void playCastGrunt() {
        long now = System.currentTimeMillis();
        if (now - lastVoiceMs >= 2400L) {
            lastVoiceMs = now;
            playRandom(CAST_VOICE_SOUNDS);
        }
    }

    public void playArrowShot() {
        playRandom(ARROW_SHOOT_SOUNDS);
    }

    public void playSniperShot() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_SNIPER_SHOT);
    }

    public void playFanVolley() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_FAN_VOLLEY);
        playBattleCry();
    }

    public void playReposition() {
        playTeleport();
    }

    public void playBeamCharge() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_BEAM_CHARGE);
        playCastGrunt();
    }

    public void playBeamFire() {
        Audio.getInstance().getAudioPlayer().stopSound(Sound.RORIC_BEAM_CHARGE);
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_BEAM_FIRE);
    }

    public void playBladeStrike() {
        playBattleCry();
        playRandom(BLADE_STRIKE_SOUNDS);
    }

    public void playArrowRain() {
        playCastGrunt();
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_ARROW_RAIN_THORN_QUAKE);
    }

    public void playTeleport() {
        long now = System.currentTimeMillis();
        if (now - lastTeleportMs >= 260L) {
            lastTeleportMs = now;
            Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_TELEPORT);
        }
    }

    public void playCloneSummon() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_CLONE_SUMMON);
    }

    public void playCloneShatter() {
        playRandom(CLONE_SHATTER_SOUNDS);
    }

    public void playOrbVolley() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_ORB_VOLLEY);
    }

    public void playNovaShatter() {
        Audio.getInstance().getAudioPlayer().playSound(Sound.RORIC_NOVA_SHATTER);
    }

    private void playRandom(Sound[] pool) {
        Audio.getInstance().getAudioPlayer().playSound(pool[rand.nextInt(pool.length)]);
    }
}