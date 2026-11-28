package pl.catalog.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.SplittableRandom;

import org.junit.jupiter.api.Test;

class ZipfSamplerTest {

	@Test
	void samplesWithinRangeWithALongTail() {
		ZipfSampler sampler = ZipfSampler.zipf(1000, 1.05);
		SplittableRandom random = new SplittableRandom(1);
		int[] counts = new int[1000];

		for (int i = 0; i < 200_000; i++) {
			counts[sampler.sample(random)]++;
		}

		assertThat(counts[0]).isGreaterThan(counts[9] * 5); // rank 1 is far more popular than rank 10
		assertThat(counts[9]).isGreaterThan(counts[999]);
		assertThat(counts[999]).isPositive(); // the tail is still used
	}

	@Test
	void weightedSamplerNeverPicksZeroWeight() {
		ZipfSampler sampler = ZipfSampler.weighted(new double[] {0, 1, 0, 3});
		SplittableRandom random = new SplittableRandom(2);

		for (int i = 0; i < 10_000; i++) {
			assertThat(sampler.sample(random)).isIn(1, 3);
		}
	}
}
