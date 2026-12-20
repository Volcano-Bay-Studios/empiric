package xyz.volcanobay.empiric.client.sound;

import xyz.volcanobay.empiric.Empiric;
import xyz.volcanobay.empiric.core.sound.SoundFormat;
import xyz.volcanobay.empiric.core.sound.SoundVoiceManager;

import java.util.concurrent.locks.LockSupport;

final class SoundAudioThread extends Thread {

    private static final long BLOCK_NANOS = SoundFormat.BLOCK_SIZE * 1_000_000_000L / SoundFormat.SAMPLE_RATE;
    private static final long POLL_NANOS = 500_000;
    private static final long PAUSED_POLL_NANOS = 5_000_000;
    private static final int STALL_BLOCKS = 16;

    private final OpenAlSoundOutput output;
    private final SoundVoiceManager manager;
    private volatile boolean running = true;
    private volatile boolean paused;

    SoundAudioThread(OpenAlSoundOutput output, SoundVoiceManager manager, boolean paused) {
        super("Empiric Sound");
        this.output = output;
        this.manager = manager;
        this.paused = paused;
        setDaemon(true);
        setPriority(Thread.MAX_PRIORITY - 1);
    }

    void setPausedState(boolean paused) {
        this.paused = paused;
    }

    void shutdown() {
        running = false;
        LockSupport.unpark(this);
        try {
            join(1000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void run() {
        try {
            output.open();
            loop();
        } catch (Throwable throwable) {
            Empiric.LOGGER.error("The sound thread stopped", throwable);
        } finally {
            output.close();
            manager.resetOutput();
        }
    }

    private void loop() {
        boolean appliedPause = false;
        long lastBlock = System.nanoTime();
        while (running) {
            if (paused != appliedPause) {
                appliedPause = paused;
                output.setPaused(appliedPause);
            }
            if (appliedPause) {
                LockSupport.parkNanos(PAUSED_POLL_NANOS);
                lastBlock = System.nanoTime();
                continue;
            }
            output.reclaim();
            long now = System.nanoTime();
            if (!isDue(now - lastBlock)) {
                LockSupport.parkNanos(POLL_NANOS);
                continue;
            }
            long blockStart = manager.clock();
            manager.renderBlock();
            output.finishBlock(manager.clock() != blockStart, blockStart);
            lastBlock = output.hasActiveSources() ? now : Math.max(lastBlock + BLOCK_NANOS, now - BLOCK_NANOS);
        }
    }

    private boolean isDue(long sinceLastBlock) {
        if (!output.hasActiveSources()) {
            return sinceLastBlock >= BLOCK_NANOS;
        }
        return output.needsBlock() || sinceLastBlock >= BLOCK_NANOS * STALL_BLOCKS;
    }
}
