import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;

final class BackgroundMusic implements AutoCloseable {
    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "campus-bgm");
        thread.setDaemon(true);
        return thread;
    });
    private Clip clip;
    private volatile boolean enabled = true;
    private volatile boolean paused;
    private volatile int volume = 70;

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
        applyVolume();
        if (enabled && !paused) {
            if (!clip.isRunning()) clip.loop(Clip.LOOP_CONTINUOUSLY);
        } else {
            clip.stop();
        }
    }

    private void applyVolume() {
        if (clip == null || !clip.isOpen()) return;
        if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
            FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
            if (volume == 0) gain.setValue(gain.getMinimum());
            else {
                float ratio = volume / 100f;
                float value = gain.getMinimum()
                    + (gain.getMaximum() - gain.getMinimum()) * ratio;
                gain.setValue(Math.min(gain.getMaximum(), Math.max(gain.getMinimum(), value)));
            }
        }
    }

    synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!worker.isShutdown()) worker.execute(this::apply);
    }

    synchronized void setVolume(int volume) {
        this.volume = Math.max(0, Math.min(100, volume));
        if (!worker.isShutdown()) worker.execute(this::applyVolume);
    }

    synchronized void setPaused(boolean paused) {
        this.paused = paused;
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
