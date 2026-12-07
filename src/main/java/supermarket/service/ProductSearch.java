package supermarket.service;

import supermarket.algorithms.BinarySearch;
import supermarket.algorithms.MergeSort;
import supermarket.model.Product;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

// finds products by the start of any word in their name, or by exact id
// W = different words, K = products matched, P = products
public class ProductSearch {

    // match quality, higher comes first
    public static final int EXACT = 4;        // whole name or id
    public static final int NAME_PREFIX = 3;  // name starts with the query
    public static final int WORD_PREFIX = 2;  // other words start with the query
    public static final int ALL = 1;          // empty query, everything matches

    // best match first, then available, then most centre stock, then name
    private static final Comparator<SearchResult> BEST_FIRST =
            Comparator.comparingInt(SearchResult::rank).reversed()
                    .thenComparing(r -> r.product().isAvailable() ? 0 : 1)
                    .thenComparing(Comparator.comparingLong(SearchResult::centreStock).reversed())
                    .thenComparing(r -> r.product().getName())
                    .thenComparing(r -> r.product().getProductId());

    private final SupermarketNetwork network;

    // every different word in the product names, sorted, so every word with the same prefix sits together
    // productsWith.get(i) are the products with words.get(i) in their name
    private final List<String> words = new ArrayList<>();
    private final List<Set<Product>> productsWith = new ArrayList<>();

    public ProductSearch(SupermarketNetwork network) {
        this.network = network;

        // O(P) to group them by word, then O(W log W) to sort the words once
        Map<String, Set<Product>> byWord = new HashMap<>();
        for (Product product : network.getProducts()) {
            for (String word : words(product.getName())) {
                byWord.computeIfAbsent(word, w -> new HashSet<>()).add(product);
            }
        }
        words.addAll(byWord.keySet());
        MergeSort.sort(words, Comparator.naturalOrder());
        for (String word : words) {
            productsWith.add(byWord.get(word));
        }
    }

    // category can be null for every category
    public List<SearchResult> search(String query, String category) {
        List<String> queryWords = words(query);
        Set<Product> matches;

        if (queryWords.isEmpty()) {
            // punctuation only isnt the same as an empty search box
            if (!normalise(query).isEmpty()) {
                return new ArrayList<>();
            }
            matches = new LinkedHashSet<>(category == null
                    ? network.getProducts() : network.getProductsInCategory(category));
        } else {
            // every query word has to match, so keep only what they share
            matches = null;
            for (String word : queryWords) {
                Set<Product> found = productsWithPrefix(word);
                if (matches == null) {
                    matches = found;
                } else {
                    matches.retainAll(found);
                }
                if (matches.isEmpty()) break;
            }

            // exact id typed in
            Product byId = network.getProduct(query.trim().toUpperCase(Locale.ROOT));
            if (byId != null) {
                matches.add(byId);
            }
        }

        return rank(matches, query, category);
    }

    // O(P * name length), checks every name
    // same results as search for any query, kept so the index can be checked and timed against it
    public List<SearchResult> searchByScan(String query, String category) {
        List<String> queryWords = words(query);
        Set<Product> matches = new HashSet<>();
        boolean emptyQuery = normalise(query).isEmpty();

        for (Product product : network.getProducts()) {
            if (emptyQuery) {
                matches.add(product);
            } else if (!queryWords.isEmpty()) {
                boolean byId = product.getProductId().equals(query.trim().toUpperCase(Locale.ROOT));
                if (byId || allWordsMatch(queryWords, words(product.getName()))) {
                    matches.add(product);
                }
            }
        }
        return rank(matches, query, category);
    }

    // O(log W + K), binary search finds the first word with the prefix, then it reads on until one doesnt have it
    private Set<Product> productsWithPrefix(String prefix) {
        Set<Product> found = new HashSet<>();
        for (int i = BinarySearch.firstAtLeast(words, prefix); i < words.size() && words.get(i).startsWith(prefix); i++) {
            found.addAll(productsWith.get(i));
        }
        return found;
    }

    // O(K log K)
    private List<SearchResult> rank(Set<Product> matches, String query, String category) {
        String text = normalise(query);
        List<SearchResult> results = new ArrayList<>();

        for (Product product : matches) {
            if (category != null && !product.getCategory().equals(category)) continue;
            results.add(new SearchResult(product, matchRank(product, text),
                    network.getCentreTotal(product.getProductId())));
        }

        MergeSort.sort(results, BEST_FIRST);
        return results;
    }

    private int matchRank(Product product, String text) {
        if (text.isEmpty()) return ALL;

        String name = normalise(product.getName());
        if (name.equals(text) || normalise(product.getProductId()).equals(text)) return EXACT;
        if (name.startsWith(text)) return NAME_PREFIX;
        return WORD_PREFIX;
    }

    private static boolean allWordsMatch(List<String> queryWords, List<String> nameWords) {
        for (String queryWord : queryWords) {
            boolean found = false;
            for (String nameWord : nameWords) {
                if (nameWord.startsWith(queryWord)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private static String normalise(String text) {
        return text == null ? "" : text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    // split into lowercase words, ignoring punctuation
    private static List<String> words(String text) {
        List<String> result = new ArrayList<>();
        for (String word : normalise(text).split("[^\\p{L}\\p{N}]+")) {
            if (!word.isEmpty()) {
                result.add(word);
            }
        }
        return result;
    }
}
