package supermarket.service;

// points each factor gave a request, higher means send stock sooner
// kept separate so the total can be explained
public record PriorityScore(double urgency, double deadline, double stock,
                            double quantity, double demand, double waiting) {

    public double total() {
        return urgency + deadline + stock + quantity + demand + waiting;
    }
}
