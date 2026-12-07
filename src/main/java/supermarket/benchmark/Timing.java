package supermarket.benchmark;

// how long one way of doing something took, in nanoseconds for each operation
// low and high are the 10th and 90th percentiles
public record Timing(String experiment, String variant, int size, double median, double low, double high,
                     int rounds, int operations) {
}
