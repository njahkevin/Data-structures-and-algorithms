package supermarket.events;

// something that happened, and what it changed
// rescored is how many request scores had to be worked out again, out of open
public record NetworkEvent(int day, EventType type, String description, String effect, long rescored, int open) {
}
