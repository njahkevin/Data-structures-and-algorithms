package supermarket.service;

import supermarket.model.Product;

// one search hit, rank is how good the match is (higher is better)
public record SearchResult(Product product, int rank, long centreStock) {
}
