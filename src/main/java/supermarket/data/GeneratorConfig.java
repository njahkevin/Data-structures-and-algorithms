package supermarket.data;

// how big a simulated network should be
// the same config always generates the same network
public record GeneratorConfig(long seed, int centres, int stores, int products, int historyDays) {

    public GeneratorConfig {
        if (centres <= 0 || stores <= 0 || products <= 0) {
            throw new IllegalArgumentException("Centres, stores and products must all be at least 1");
        }
        if (historyDays < 0) {
            throw new IllegalArgumentException("History days cannot be negative");
        }
    }

    public static GeneratorConfig small(long seed) {
        return new GeneratorConfig(seed, 3, 12, 60, 56);
    }

    public static GeneratorConfig medium(long seed) {
        return new GeneratorConfig(seed, 5, 40, 200, 56);
    }

    // shorter history, or the sales would use too much memory
    public static GeneratorConfig large(long seed) {
        return new GeneratorConfig(seed, 8, 100, 500, 28);
    }
}
