package supermarket.demand;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import supermarket.data.DataGenerator;
import supermarket.data.GeneratorConfig;
import supermarket.data.Spike;
import supermarket.model.DistributionCentre;
import supermarket.model.Product;
import supermarket.model.SaleRecord;
import supermarket.model.Store;
import supermarket.service.RequestManager;
import supermarket.service.SupermarketNetwork;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DemandAnalyzerTest {

    private SupermarketNetwork network;
    private RequestManager manager;
    private DemandAnalyzer analyzer;

    @BeforeEach
    void setUp() {
        network = new SupermarketNetwork();
        network.addCentre(new DistributionCentre("D1", "West", 0, 0));
        network.addStore(new Store("S1", "Ashbourne", 0, 0));
        network.addStore(new Store("S2", "Bramley", 0, 0));
        manager = new RequestManager(network);
        analyzer = new DemandAnalyzer(network, manager);
    }

    private void product(String id) {
        network.addProduct(new Product(id, "Product " + id, "Dairy"));
    }

    private void sell(String store, String product, int day, int units) {
        network.addSale(new SaleRecord(store, product, day, units));
    }

    // the same amount every day, up to but not including the last day
    private void sellDaily(String store, String product, int days, int units) {
        for (int day = 0; day < days; day++) sell(store, product, day, units);
    }

    // one amount for each week, spread over its 7 days
    private void sellWeeks(String product, int... perDay) {
        for (int week = 0; week < perDay.length; week++) {
            for (int day = 0; day < 7; day++) sell("S1", product, week * 7 + day, perDay[week]);
        }
        network.setCurrentDay(perDay.length * 7);
    }

    private ProductDemand only() {
        return analyzer.products().get(0);
    }

    // ==================== PRODUCTS ====================

    @Test
    void ranksProductsAndSplitsIntoFifths() {
        for (int i = 1; i <= 10; i++) {
            product("P" + i);
            sellDaily("S1", "P" + i, 28, i);
        }
        network.setCurrentDay(28);

        List<ProductDemand> products = analyzer.products();
        assertEquals("P10", products.get(0).productId());
        assertEquals(280L, products.get(0).units());
        assertEquals(10.0, products.get(0).perDay(), 1e-9);
        assertEquals("P1", products.get(9).productId());

        assertEquals(Level.HIGH, products.get(1).level());
        assertEquals(Level.NORMAL, products.get(2).level());
        assertEquals(Level.NORMAL, products.get(7).level());
        assertEquals(Level.LOW, products.get(8).level());
    }

    @Test
    void tooFewProductsForFifthsAreAllNormal() {
        product("P1");
        sellDaily("S1", "P1", 28, 5);
        network.setCurrentDay(28);
        assertEquals(Level.NORMAL, only().level());
    }

    @Test
    void highestAndLowestMatchTheFullRanking() {
        SupermarketNetwork big = new DataGenerator(new GeneratorConfig(9, 2, 3, 50, 28)).generate();
        DemandAnalyzer bigAnalyzer = new DemandAnalyzer(big, new RequestManager(big));
        List<ProductDemand> ranked = bigAnalyzer.products();
        for (int i = 0; i < 5; i++) {
            assertEquals(ranked.get(i).productId(), bigAnalyzer.highest(5).get(i).getProductId());
            assertEquals(ranked.get(49 - i).units(), big.getDemand().recent(
                    big.getDemand().getProductSeries(bigAnalyzer.lowest(5).get(i).getProductId())));
        }
    }

    // ==================== TRENDS ====================

    // every slope is 10 a day, so 70 a week, and the middle week is 1050
    @Test
    void steadyClimbIsMeasuredExactly() {
        product("P1");
        sellWeeks("P1", 130, 140, 150, 160, 170);
        assertEquals(Trend.RISING, only().trend());
        assertEquals(70.0 / 1050, only().weeklyChange(), 1e-9);
    }

    @Test
    void fallingIsTheOtherWay() {
        product("P1");
        sellWeeks("P1", 170, 160, 150, 140, 130);
        assertEquals(Trend.FALLING, only().trend());
        assertEquals(-70.0 / 1050, only().weeklyChange(), 1e-9);
    }

    @Test
    void thresholdIsThreePercent() {
        product("P1");
        sellWeeks("P1", 97, 100, 103); // exactly 3%
        assertEquals(Trend.RISING, only().trend());

        setUp();
        product("P1");
        sellWeeks("P1", 971, 1000, 1029); // 2.9%
        assertEquals(Trend.STEADY, only().trend());

        setUp();
        product("P1");
        sellWeeks("P1", 103, 100, 97);
        assertEquals(Trend.FALLING, only().trend());
    }

    @Test
    void oneFreakWeekIsNotATrend() {
        product("P1");
        sellWeeks("P1", 100, 100, 100, 100, 100, 400);
        assertEquals(Trend.STEADY, only().trend());
    }

    @Test
    void onlyTheLastSixWeeksCount() {
        product("P1");
        sellWeeks("P1", 10, 30, 50, 70, 90, 100, 100, 100, 100, 100, 100, 100);
        assertEquals(Trend.STEADY, only().trend());
    }

    @Test
    void weekendsAreNotATrend() {
        product("P1");
        for (int day = 0; day < 31; day++) sell("S1", "P1", day, day % 7 >= 5 ? 30 : 10);
        network.setCurrentDay(31); // a thursday, so the weeks start part way through
        assertEquals(Trend.STEADY, only().trend());
        assertEquals(0.0, only().weeklyChange(), 1e-9);
    }

    @Test
    void needsThreeFullWeeks() {
        product("P1");
        sellDaily("S1", "P1", 20, 5);
        network.setCurrentDay(20);
        assertEquals(Trend.UNKNOWN, only().trend());
        network.setCurrentDay(21);
        assertNotEquals(Trend.UNKNOWN, only().trend());
    }

    @Test
    void noSalesIsUnknownNotAnError() {
        product("P1");
        network.setCurrentDay(40);
        assertEquals(Trend.UNKNOWN, only().trend());
    }

    // a typical week sold nothing, so theres no sensible percentage
    @Test
    void mostlyEmptyWeeksAreUnknown() {
        product("P1");
        sellWeeks("P1", 0, 0, 10);
        assertEquals(Trend.UNKNOWN, only().trend());
    }

    // ==================== STORES AND WEEKDAYS ====================

    @Test
    void storesAreComparedToTheAverageStore() {
        product("P1");
        sellDaily("S1", "P1", 28, 10);
        sellDaily("S2", "P1", 28, 30);
        network.setCurrentDay(28);

        List<StoreDemand> stores = analyzer.stores();
        assertEquals("S2", stores.get(0).storeId());
        assertEquals(0.5, stores.get(0).againstAverage(), 1e-9);
        assertEquals(-0.5, stores.get(1).againstAverage(), 1e-9);
        assertEquals(30.0, stores.get(0).perDay(), 1e-9);
    }

    @Test
    void weekdaysUseWholeWeeksOnly() {
        product("P1");
        for (int day = 0; day < 17; day++) sell("S1", "P1", day, day % 7 == 5 ? 80 : 10);
        sell("S1", "P1", 1, 5000); // before the last two whole weeks, days 3 to 16
        network.setCurrentDay(17);

        List<WeekdayDemand> weekdays = analyzer.weekdays();
        assertEquals(7, weekdays.size());
        assertEquals(5, weekdays.get(5).weekday());
        assertEquals(80.0, weekdays.get(5).perDay(), 1e-9);
        assertEquals(10.0, weekdays.get(1).perDay(), 1e-9);
        assertEquals(3.0, weekdays.get(5).againstAverage(), 1e-9); // 80 against an average of 20
    }

    @Test
    void weekdaysNeedAFullWeek() {
        network.setCurrentDay(6);
        assertTrue(analyzer.weekdays().isEmpty());
    }

    // ==================== UNUSUAL INCREASES ====================

    // 10 a day for 6 weeks, then whatever the test adds on top
    private void usualTen(int days) {
        product("P1");
        sellDaily("S1", "P1", days, 10);
    }

    private void extra(int day, int units) {
        sell("S1", "P1", day, units);
    }

    @Test
    void findsARunOfHighDays() {
        usualTen(42);
        for (int day = 35; day <= 37; day++) extra(day, 20);
        network.setCurrentDay(42);

        List<Increase> increases = analyzer.increases();
        assertEquals(1, increases.size());
        assertEquals(new Increase("S1", "P1", 35, 37, 90, 30), increases.get(0));
        assertEquals(3.0, increases.get(0).times(), 1e-9);
    }

    @Test
    void stillGoingYesterdayCounts() {
        usualTen(42);
        extra(40, 20);
        extra(41, 20);
        network.setCurrentDay(42);
        assertEquals(41, analyzer.increases().get(0).endDay());
    }

    @Test
    void oneHighDayIsIgnored() {
        usualTen(42);
        extra(36, 90);
        network.setCurrentDay(42);
        assertTrue(analyzer.increases().isEmpty());
    }

    @Test
    void separateRunsAreReportedSeparately() {
        usualTen(42);
        for (int day : new int[]{30, 31, 38, 39, 40}) extra(day, 30 + day);
        network.setCurrentDay(42);
        assertEquals(2, analyzer.increases().size());
        assertTrue(analyzer.increases().get(0).times() > analyzer.increases().get(1).times());
        assertEquals(38, analyzer.increases().get(0).startDay());
        // nothing carries over from the first run
        assertEquals(30.0, analyzer.increases().get(0).usual(), 1e-9);
        assertEquals(30 + 3 * 30 + 38 + 39 + 40L, analyzer.increases().get(0).sold());
        assertEquals(20 + 2 * 30 + 30 + 31L, analyzer.increases().get(1).sold());
    }

    @Test
    void exactlyDoubleCounts() {
        usualTen(42);
        extra(38, 10);
        extra(39, 10);
        network.setCurrentDay(42);
        assertEquals(1, analyzer.increases().size());
    }

    @Test
    void justUnderDoubleDoesnt() {
        usualTen(42);
        extra(38, 9);
        extra(39, 9);
        network.setCurrentDay(42);
        assertTrue(analyzer.increases().isEmpty());
    }

    // 2 to 6 is triple, but only 4 units
    @Test
    void tinyNumbersAreIgnored() {
        product("P1");
        sellDaily("S1", "P1", 42, 2);
        extra(38, 4);
        extra(39, 4);
        network.setCurrentDay(42);
        assertTrue(analyzer.increases().isEmpty());
    }

    @Test
    void onlyTheLast14DaysAreChecked() {
        usualTen(42);
        extra(26, 50);
        extra(27, 50);
        network.setCurrentDay(42);
        assertTrue(analyzer.increases().isEmpty());
    }

    @Test
    void weekendsAreComparedToWeekends() {
        product("P1");
        for (int day = 0; day < 42; day++) sell("S1", "P1", day, day % 7 >= 5 ? 30 : 10);
        network.setCurrentDay(42);
        assertTrue(analyzer.increases().isEmpty());
    }

    @Test
    void aPastSpikeDoesntHideANewOne() {
        usualTen(42);
        extra(24, 90);
        extra(25, 90); // the same weekdays two weeks before
        extra(38, 20);
        extra(39, 20);
        network.setCurrentDay(42);
        assertEquals(1, analyzer.increases().size());
        assertEquals(20.0, analyzer.increases().get(0).usual(), 1e-9);
    }

    @Test
    void needsTwoEarlierWeeksToCompare() {
        usualTen(13);
        extra(11, 50);
        extra(12, 50);
        network.setCurrentDay(13);
        assertTrue(analyzer.increases().isEmpty());
    }

    // ==================== SHORTAGES ====================

    private void stocked(String store, int quantity) {
        network.addStockRecord(store, "P1", quantity, 1);
    }

    @Test
    void soonestToRunOutComesFirst() {
        product("P1");
        stocked("S1", 20);
        stocked("S2", 5);
        sellDaily("S1", "P1", 28, 10);
        sellDaily("S2", "P1", 28, 10);
        network.setCurrentDay(28);

        List<ShortageRisk> shortages = analyzer.shortages();
        assertEquals(2, shortages.size());
        assertEquals("S2", shortages.get(0).storeId());
        assertEquals(0.5, shortages.get(0).daysLeft(), 1e-9);
        assertEquals(2.0, shortages.get(1).daysLeft(), 1e-9);
    }

    @Test
    void threeDaysOrMoreIsFine() {
        product("P1");
        stocked("S1", 30);
        sellDaily("S1", "P1", 28, 10);
        network.setCurrentDay(28);
        assertTrue(analyzer.shortages().isEmpty());
    }

    @Test
    void nothingSellingMeansNoShortage() {
        product("P1");
        stocked("S1", 0);
        network.setCurrentDay(28);
        assertTrue(analyzer.shortages().isEmpty());
    }

    // the last week sold nothing, so only the 28 day average of 7.5 shows the problem
    @Test
    void aSlowWeekDoesntHideAShortage() {
        product("P1");
        stocked("S1", 20);
        sellDaily("S1", "P1", 21, 10);
        network.setCurrentDay(28); // the last week was spent out of stock
        assertEquals(7.5, analyzer.shortages().get(0).perDay(), 1e-9);
    }

    @Test
    void aFastWeekIsNoticed() {
        product("P1");
        stocked("S1", 40);
        for (int day = 0; day < 28; day++) sell("S1", "P1", day, day < 21 ? 5 : 20);
        network.setCurrentDay(28);
        assertEquals(20.0, analyzer.shortages().get(0).perDay(), 1e-9);
        assertEquals(2.0, analyzer.shortages().get(0).daysLeft(), 1e-9);
    }

    @Test
    void showsWhatCouldHelp() {
        product("P1");
        stocked("S1", 1);
        network.addStockRecord("D1", "P1", 70, 0);
        sellDaily("S1", "P1", 28, 10);
        network.setCurrentDay(28);
        assertEquals(0L, analyzer.shortages().get(0).onOrder());
        assertEquals(70L, analyzer.shortages().get(0).centreStock());

        manager.create("S1", "P1", 30, 30, false);
        manager.create("S1", "P1", 12, 30, false);
        assertEquals(42L, analyzer.shortages().get(0).onOrder());

        // withdrawn stock is no help
        network.setProductAvailable("P1", false);
        assertEquals(0L, analyzer.shortages().get(0).centreStock());
    }

    // ==================== AGAINST THE PLANTED TRUTH ====================

    // the generators noise is mild, so this shows the rules work, not how they would do on real data
    @Test
    void findsThePlantedTrends() {
        for (long seed = 1; seed <= 5; seed++) {
            DataGenerator generator = new DataGenerator(GeneratorConfig.small(seed));
            SupermarketNetwork big = generator.generate();
            for (ProductDemand product : new DemandAnalyzer(big, new RequestManager(big)).products()) {
                Trend planted = generator.getRisingProducts().contains(product.productId()) ? Trend.RISING
                        : generator.getFallingProducts().contains(product.productId()) ? Trend.FALLING : Trend.STEADY;
                assertEquals(planted, product.trend());
            }
        }
    }

    @Test
    void findsMostPlantedSpikesWithNoFalseAlarms() {
        int planted = 0;
        int found = 0;
        for (long seed = 1; seed <= 10; seed++) {
            DataGenerator generator = new DataGenerator(GeneratorConfig.small(seed));
            SupermarketNetwork big = generator.generate();
            List<Increase> increases = new DemandAnalyzer(big, new RequestManager(big)).increases();

            for (Increase increase : increases) {
                assertTrue(generator.getSpikes().stream().anyMatch(spike -> overlaps(spike, increase)));
            }
            for (Spike spike : generator.getSpikes()) {
                planted++;
                if (increases.stream().anyMatch(increase -> overlaps(spike, increase))) found++;
            }
        }
        // slow sellers are missed on purpose
        assertTrue(found >= planted * 0.7 && found < planted);
    }

    private boolean overlaps(Spike spike, Increase increase) {
        return spike.storeId().equals(increase.storeId()) && spike.productId().equals(increase.productId())
                && increase.startDay() <= spike.endDay() && increase.endDay() >= spike.startDay();
    }
}
