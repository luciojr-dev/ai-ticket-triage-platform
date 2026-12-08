package dev.lucio.triage.ratelimit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RateLimitFilterTest {

    @Test
    void tokenBucketLimitsBurstAndReportsRetryAfter() {
        var bucket = new RateLimitFilter.TokenBucket(3, 1);
        assertThat(bucket.tryConsume()).isZero();
        assertThat(bucket.tryConsume()).isZero();
        assertThat(bucket.tryConsume()).isZero();
        assertThat(bucket.tryConsume()).isPositive();
    }
}
