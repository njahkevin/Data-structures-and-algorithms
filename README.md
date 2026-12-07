# Supermarket Distribution & Stock System

A Java app for a supermarket chain. It tracks stock at stores and distribution centres, ranks stores' requests for more stock, shares out stock when there isn't enough, and looks for patterns in sales.

All the data is made up from a seed number, so the same seed always gives the same data.

## What you need

- Java 21 or newer (the JDK, not just the JRE)
- JUnit 5, only if you want to run the tests

Nothing else. It only uses the standard Java libraries.

## Installing

1. Install a JDK, 21 or newer, from https://adoptium.net or https://www.oracle.com/java
2. Check it worked:

```bash
java -version
```

It should say 21 or higher.

3. Unzip the project anywhere and open a terminal in the project folder (the one with this file in it).

## Compiling

Turns the code in `src` into a program in `target`:

```bash
javac --release 21 -d target/classes $(find src/main/java -name '*.java')
```

This works on Mac and Linux. On Windows use an IDE (see below), or Git Bash.

## Running

```bash
java -cp target/classes supermarket.Main
```

Or make a single file you can run anywhere:

```bash
jar --create --file target/supermarket.jar --main-class supermarket.Main -C target/classes .
```

```bash
java -jar target/supermarket.jar
```

### In an IDE (IntelliJ, Eclipse, VS Code)

Open the project folder, mark `src/main/java` as the source folder, then run `supermarket.Main`.

## Configuring

There are no config files. Everything is picked while the app runs.

- **Network size and seed:** Network > Generate network (Cmd/Ctrl + N). Small, medium or large, and any whole number as the seed. It starts with small and seed 42.
- **Next day:** Network > Next day (Cmd/Ctrl + D). Stores sell, suppliers deliver and low stores ask for more.
- **Allocation strategy:** pick one on the Allocation tab before pressing Send stock.
- **Events:** deliveries, stock losses, withdrawn products, urgent requests and demand spikes are on the Events tab.

Nothing is saved. Closing the app, or making a new network, loses the current one.

## Using it

| Tab | What it does |
|---|---|
| Inventory | search and filter stock, and see which centres hold a product |
| Requests | requests in priority order, why each has its score, and creating, cancelling or marking them urgent |
| Allocation | compares three ways of sharing out stock, and sends it |
| Demand | best sellers, trends, unusual increases, busiest days and what is running out |
| Events | make things happen, and see a log of everything |

Keys: Cmd/Ctrl + 1 to 5 switches tabs, Tab moves between controls, arrow keys move through a table, F8 goes to its headings for sorting.

## Demo

Goes through every feature in a few seconds, without the window, checking everything as it goes. Compile first.

```bash
java -cp target/classes supermarket.demo.DemoScenario
```

It should end with "Finished, every check passed".

## Tests

1. Download `junit-platform-console-standalone-1.11.4.jar` from Maven Central: https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/1.11.4/
2. Save it in the project folder as `junit.jar`
3. Compile the app (see above), then the tests:

```bash
javac --release 21 -cp target/classes:junit.jar -d target/test-classes $(find src/test/java -name '*.java')
```

4. Run them:

```bash
java -jar junit.jar execute --class-path target/classes:target/test-classes --scan-class-path target/test-classes
```

It should say 257 tests successful. In an IDE, mark `src/test/java` as the test folder, add JUnit 5 and run them from there.

## Benchmarks

Times the data structures against simpler ways of doing the same thing, and compares the allocation strategies. Compile first.

A quick check that saves nothing:

```bash
java -cp target/classes supermarket.benchmark.BenchmarkRunner quick
```

The full run takes a few minutes and replaces the files in `benchmark-results`:

```bash
java -cp target/classes supermarket.benchmark.BenchmarkRunner
```

## Folders

```
src/main/java/supermarket/
    Main.java       starts the app
    model/          products, stores, centres, stock, requests, sales
    algorithms/     merge sort and binary search, written out by hand
    service/        lookups, search, demand totals, the request queue and scores
    allocation/     the three ways of sharing out stock
    demand/         finds patterns in sales
    events/         everything that can happen while it runs
    data/           makes the data up, and runs each day
    ui/             the window and tabs
    benchmark/      the timing and comparison experiments
    demo/           the demo, and a check that everything is right
src/test/java/      the tests, in the same folders as what they test
benchmark-results/  results from the last full benchmark run
target/             the compiled program, made by javac, safe to delete
```

## Rules it always keeps

- Stock can never go below zero.
- A request is never sent more than it asked for.
- A cancelled or finished request can't get more stock.
- A plan to send stock either happens completely or not at all.
