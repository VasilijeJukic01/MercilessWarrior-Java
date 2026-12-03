package platformer.engine;

import platformer.engine.animation.AssetManager;
import platformer.engine.animation.SpriteManager;
import platformer.engine.audio.Audio;
import platformer.engine.core.Framework;
import platformer.engine.core.config.GameLaunchConfig;
import platformer.engine.core.loading.LoadingProgressTracker;
import platformer.vfx.particles.ambient.SunbeamParticle;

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