package com.lithiumoxide.ai;

import net.minecraft.util.RandomSource;

/**
 * Public equivalent of package-private {@code AcquirePoi$JitteredLinearRetry} for
 * {@code AcquirePoiBitmaskMixin} without needing an access widener.
 */
public final class PoiRetryEntry {
	private static final int MIN_INTERVAL_INCREASE = 40;
	private static final int MAX_INTERVAL_INCREASE = 40;
	private static final int MAX_RETRY_PATHFINDING_INTERVAL = 400;

	private final RandomSource random;
	private long previousAttemptTimestamp;
	private long nextScheduledAttemptTimestamp;
	private int currentDelay;

	public PoiRetryEntry(RandomSource random, long gameTime) {
		this.random = random;
		markAttempt(gameTime);
	}

	public void markAttempt(long gameTime) {
		this.previousAttemptTimestamp = gameTime;
		final int delay = this.currentDelay + this.random.nextInt(MAX_INTERVAL_INCREASE) + MIN_INTERVAL_INCREASE;
		this.currentDelay = Math.min(delay, MAX_RETRY_PATHFINDING_INTERVAL);
		this.nextScheduledAttemptTimestamp = gameTime + (long) this.currentDelay;
	}

	public boolean isStillValid(long gameTime) {
		return gameTime - this.previousAttemptTimestamp < MAX_RETRY_PATHFINDING_INTERVAL;
	}

	public boolean shouldRetry(long gameTime) {
		return gameTime >= this.nextScheduledAttemptTimestamp;
	}
}
