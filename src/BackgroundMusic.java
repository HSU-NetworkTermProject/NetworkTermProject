import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;

final class BackgroundMusic implements AutoCloseable {
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "campus-bgm");
        thread.setDaemon(true);
        return thread;
    });
    private Clip clip;
    private volatile boolean enabled = true;

    BackgroundMusic() {
        worker.execute(() -> {
            Clip candidate = null;
            try (AudioInputStream audio = AudioSystem.getAudioInputStream(
                    Path.of("assets", "audio", "campus-bgm.wav").toFile())) {
                candidate = AudioSystem.getClip();
                candidate.open(audio);
                clip = candidate;
                apply();
            } catch (Exception error) {
                if (candidate != null) candidate.close();
                clip = null;
                System.err.println("배경음악 재생 불가: " + error.getMessage());
            }
        });
    }

    private void apply() {
        if (clip == null) return;
        if (enabled) {
            if (!clip.isRunning()) clip.loop(Clip.LOOP_CONTINUOUSLY);
        } else {
            clip.stop();
        }
    }

    synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!worker.isShutdown()) worker.execute(this::apply);
    }

    @Override public synchronized void close() {
        if (worker.isShutdown()) return;
        worker.execute(() -> {
            if (clip != null) clip.close();
        });
        worker.shutdown();
    }

    void closeOnShutdown() {
        close();
        try {
            worker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }
}
