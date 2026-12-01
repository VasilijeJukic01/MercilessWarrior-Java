package platformer;

import platformer.animation.AssetManager;
import platformer.animation.SpriteManager;
import platformer.audio.Audio;
import platformer.core.Framework;
import platformer.core.config.GameLaunchConfig;
import platformer.core.loading.LoadingProgressTracker;
import platformer.model.effects.particles.SunbeamParticle;

import java.util.concurrent.CompletableFuture;

/**
 * Core entry point for the platformer game application.
 * Manages asset loading, framework initialization, and clean handoff from the loading screen to the game window.
 */
public class AppCore {

    public static void startGame(GameLaunchConfig config, Runnable onReadyToShow) {
        LoadingProgressTracker tracker = LoadingProgressTracker.getInstance();
        tracker.update(0.05, "Loading Asset Index...");

        try {
            AssetManager.getInstance();
            tracker.update(0.10, "Loading Engine Assets...");

            CompletableFuture<Void> audioFuture = CompletableFuture.runAsync(Audio::getInstance);
            CompletableFuture<Void> spritesFuture = CompletableFuture.runAsync(() -> {
                SpriteManager.getInstance().loadAllAssets();
                SunbeamParticle.preload();
            });
            CompletableFuture.allOf(audioFuture, spritesFuture).join();

            tracker.update(0.90, "Initializing Game World...");
            Framework.getInstance().init(config);

            tracker.markLoadingComplete();
            if (onReadyToShow != null) {
                onReadyToShow.run();
            }
            Framework.getInstance().start();
        } catch (Exception e) {
            e.printStackTrace();
            tracker.update(0.0, "Error: " + e.getMessage());
        }
    }
}