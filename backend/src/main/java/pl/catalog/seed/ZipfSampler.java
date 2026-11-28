package pl.catalog.seed;

import java.util.Arrays;
import java.util.random.RandomGenerator;

/**
 * Samples indexes 0..n-1 with weights; {@link #zipf} gives the long-tail popularity typical of
 * real catalogs (a few publishers/categories hold a large share of products).
 */
final class ZipfSampler {

	private final double[] cumulative;

	private ZipfSampler(double[] weights) {
		if (weights.length == 0) {
			throw new IllegalArgumentException("No weights");
		}
		cumulative = new double[weights.length];
		double sum = 0;
		for (int i = 0; i < weights.length; i++) {
			sum += weights[i];
			cumulative[i] = sum;
		}
	}

	/** Weight of rank k (0-based) is 1 / (k + 1)^exponent. */
	static ZipfSampler zipf(int n, double exponent) {
		double[] weights = new double[n];
		for (int k = 0; k < n; k++) {
			weights[k] = 1.0 / Math.pow(k + 1, exponent);
		}
		return new ZipfSampler(weights);
	}

	static ZipfSampler weighted(double[] weights) {
		return new ZipfSampler(weights.clone());
	}

	int size() {
		return cumulative.length;
	}

	int sample(RandomGenerator random) {
		double x = random.nextDouble() * cumulative[cumulative.length - 1];
		int idx = Arrays.binarySearch(cumulative, x);
		return Math.min(idx >= 0 ? idx + 1 : -idx - 1, cumulative.length - 1);
	}
}
