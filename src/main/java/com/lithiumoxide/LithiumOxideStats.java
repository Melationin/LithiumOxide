package com.lithiumoxide;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

public final class LithiumOxideStats {
	private static final LongAdder BLOCK_HITS = new LongAdder();
	private static final LongAdder BLOCK_MISSES = new LongAdder();
	private static final LongAdder BLOCK_OFF_THREAD = new LongAdder();
	private static final LongAdder FLUID_HITS = new LongAdder();
	private static final LongAdder FLUID_MISSES = new LongAdder();
	private static final LongAdder FLUID_OFF_THREAD = new LongAdder();
	private static final LongAdder INVALIDATIONS = new LongAdder();
	private static final AtomicInteger OFF_THREAD_LOGS = new AtomicInteger();

	private LithiumOxideStats() {
	}

	public static void recordBlockHit() {
		BLOCK_HITS.increment();
	}

	public static void recordBlockMiss() {
		BLOCK_MISSES.increment();
	}

	public static void recordBlockOffThread() {
		BLOCK_OFF_THREAD.increment();
		logOffThreadSample("getBlockState");
	}

	public static void recordFluidHit() {
		FLUID_HITS.increment();
	}

	public static void recordFluidMiss() {
		FLUID_MISSES.increment();
	}

	public static void recordFluidOffThread() {
		FLUID_OFF_THREAD.increment();
		logOffThreadSample("getFluidState");
	}

	public static void recordInvalidation() {
		INVALIDATIONS.increment();
	}

	private static void logOffThreadSample(String method) {
		int idx = OFF_THREAD_LOGS.getAndIncrement();
		if (idx < 10) {
			Thread t = Thread.currentThread();
			StackTraceElement[] stack = t.getStackTrace();
			StringBuilder sb = new StringBuilder();
			int limit = Math.min(stack.length, 10);
			for (int i = 2; i < limit; i++) {
				if (i > 2) {
					sb.append(" <- ");
				}
				sb.append(stack[i].getClassName()).append('.').append(stack[i].getMethodName())
						.append(':').append(stack[i].getLineNumber());
			}
			LithiumOxideMod.LOGGER.warn("[LithiumOxide] Off-thread {} #{} on thread '{}': {}",
					method, idx + 1, t.getName(), sb);
		}
	}

	public static void reset() {
		BLOCK_HITS.reset();
		BLOCK_MISSES.reset();
		BLOCK_OFF_THREAD.reset();
		FLUID_HITS.reset();
		FLUID_MISSES.reset();
		FLUID_OFF_THREAD.reset();
		INVALIDATIONS.reset();
		OFF_THREAD_LOGS.set(0);
	}

	public static String formatStats(String reason) {
		long bh = BLOCK_HITS.sum();
		long bm = BLOCK_MISSES.sum();
		long bo = BLOCK_OFF_THREAD.sum();
		long fh = FLUID_HITS.sum();
		long fm = FLUID_MISSES.sum();
		long fo = FLUID_OFF_THREAD.sum();
		long inv = INVALIDATIONS.sum();

		long bMain = bh + bm;
		long fMain = fh + fm;
		double bRate = bMain > 0 ? (100.0 * bh / bMain) : 0.0;
		double fRate = fMain > 0 ? (100.0 * fh / fMain) : 0.0;
		long totalHits = bh + fh;
		long totalMain = bMain + fMain;
		double totalRate = totalMain > 0 ? (100.0 * totalHits / totalMain) : 0.0;

		return String.format(
				"[LithiumOxide stats (%s)] getBlockState: hits=%d, misses=%d, totalMain=%d, hitRate=%.2f%%, offThread=%d | "
						+ "getFluidState: hits=%d, misses=%d, totalMain=%d, hitRate=%.2f%%, offThread=%d | "
						+ "combined: hits=%d, totalMain=%d, hitRate=%.2f%%, invalidations=%d",
				reason,
				bh, bm, bMain, bRate, bo,
				fh, fm, fMain, fRate, fo,
				totalHits, totalMain, totalRate, inv
		);
	}

	public static void logStats(String reason) {
		LithiumOxideMod.LOGGER.info("{}", formatStats(reason));
	}
}
