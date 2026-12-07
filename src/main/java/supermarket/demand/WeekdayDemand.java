package supermarket.demand;

// an average monday, tuesday and so on, 0 is monday
public record WeekdayDemand(int weekday, double perDay, double againstAverage) {
}
