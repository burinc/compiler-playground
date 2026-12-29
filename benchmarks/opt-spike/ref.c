#include <math.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <time.h>

static uint64_t now_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000000000ULL + (uint64_t)ts.tv_nsec;
}

static int cmp_u64(const void *a, const void *b) {
    uint64_t x = *(const uint64_t *)a;
    uint64_t y = *(const uint64_t *)b;
    return (x > y) - (x < y);
}

static double double_gamma_kernel(const double *src, double *dst, int64_t n) {
    double acc = 0.0;
    for (int64_t i = 0; i < n; i++) {
        double x = src[i];
        double y = sqrt(pow(x + 0.25, 1.8));
        dst[i] = y;
        acc += y;
    }
    return acc;
}

static double float_rgb_kernel(const float *src, float *dst, int64_t n) {
    double acc = 0.0;
    for (int64_t i = 0; i < n; i++) {
        int64_t base = 3 * i;
        double r2 = pow((double)src[base] + 0.01, 0.45);
        double g2 = pow((double)src[base + 1] + 0.01, 0.45);
        double b2 = pow((double)src[base + 2] + 0.01, 0.45);
        dst[base] = (float)r2;
        dst[base + 1] = (float)g2;
        dst[base + 2] = (float)b2;
        acc += r2 + g2 + b2;
    }
    return acc;
}

int main(void) {
    const int64_t d_n = 65536;
    double *d_src = malloc((size_t)d_n * sizeof(double));
    double *d_dst = malloc((size_t)d_n * sizeof(double));
    for (int64_t i = 0; i < d_n; i++) {
        d_src[i] = 0.1 + 0.0001 * (double)i;
    }

    const int64_t f_n = 32768;
    float *f_src = malloc((size_t)(3 * f_n) * sizeof(float));
    float *f_dst = malloc((size_t)(3 * f_n) * sizeof(float));
    for (int64_t i = 0; i < f_n; i++) {
        double t = (double)i / (double)f_n;
        f_src[3 * i] = (float)(0.05 + 0.9 * t);
        f_src[3 * i + 1] = (float)(0.1 + 0.8 * (1.0 - t));
        f_src[3 * i + 2] = (float)(0.15 + 0.7 * t);
    }

    uint64_t times[5];
    volatile double sink = 0.0;
    for (int w = 0; w < 2; w++) sink = double_gamma_kernel(d_src, d_dst, d_n);
    for (int k = 0; k < 5; k++) {
        uint64_t t0 = now_ns();
        sink = double_gamma_kernel(d_src, d_dst, d_n);
        times[k] = now_ns() - t0;
    }
    qsort(times, 5, sizeof(uint64_t), cmp_u64);
    printf("OPTBENCH|double-array gamma 64k|%llu|%llu|%lld\n",
           (unsigned long long)times[2], (unsigned long long)times[0],
           (long long)floor(sink * 1000.0 + 0.5));

    for (int w = 0; w < 2; w++) sink = float_rgb_kernel(f_src, f_dst, f_n);
    for (int k = 0; k < 5; k++) {
        uint64_t t0 = now_ns();
        sink = float_rgb_kernel(f_src, f_dst, f_n);
        times[k] = now_ns() - t0;
    }
    qsort(times, 5, sizeof(uint64_t), cmp_u64);
    printf("OPTBENCH|float-array rgb-pow 32k|%llu|%llu|%lld\n",
           (unsigned long long)times[2], (unsigned long long)times[0],
           (long long)floor(sink * 1000.0 + 0.5));

    free(d_src);
    free(d_dst);
    free(f_src);
    free(f_dst);
    return 0;
}
